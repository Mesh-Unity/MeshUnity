// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.meshunity.app.GroupPacket.*;
import static org.meshunity.app.RadioPackets.BROADCAST;
import static org.meshunity.app.RadioPackets.UNITY;

/**
 * Closed conversations routed by the owner's radio over authenticated radio DMs. The owner (creator) relays every
 * message; admins can invite and remove plain members by asking the owner's radio, which checks the hierarchy
 * owner > admin > member. Members receive the roster, and each member's public key is pinned at admission.
 */
final class ManagedGroups {
    static final int FIRST_CHANNEL = 256, ARCHIVE = 0, PENDING = 1, ACTIVE = 2, REVOKED = 3;
    static final int MEMBER = 0, ADMIN = 1, OWNER = 2;
    static final int ACT_REMOVE = 1, ACT_INVITE = 2, ACT_LEAVE = 3, ACT_ROSTER = 4, ACT_PROMOTE = 5;
    private static final int MAX_MEMBERS = 12;
    /** Names stored for a group while its invite waits or after it is refused; {@link Group#title} shows them translated. */
    private static final String INVITE_PENDING = "Convite pendente", INVITE_REFUSED = "Convite recusado"; // chave interna
    private final java.util.Map<String, byte[][]> rosterPages = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> rosterVersions = new java.util.HashMap<>();
    private final Store store;
    private final SharedPreferences prefs;

    ManagedGroups(Store store, SharedPreferences prefs) {
        this.store = store;
        this.prefs = prefs;
    }

    static final class Group {
        final Wire.Network net;
        final String id, name, admin, owner, request;
        final int channel, state;
        final byte[] secret;

        Group(Wire.Network net, Cursor c) {
            this.net = net;
            id = c.getString(0); channel = c.getInt(1); name = c.getString(2); admin = c.getString(3);
            owner = c.getString(4); state = c.getInt(5); secret = c.getBlob(6); request = c.getString(7);
        }

        boolean administrator() { return state == ACTIVE && owner.equals(admin); }

        /** The name to show: the placeholder names of a pending or refused invite are stored in Portuguese. */
        String title() {
            if (state == PENDING && INVITE_PENDING.equals(name)) return Text.get(R.string.misc_group_invite_pending);
            if (state == ARCHIVE && INVITE_REFUSED.equals(name)) return Text.get(R.string.misc_group_invite_refused);
            return name;
        }
    }

    private static final String SELECT = "SELECT gid,ch,name,admin,owner,state,secret,request FROM managed_group WHERE net=?";
    private SQLiteDatabase db() { return store.getWritableDatabase(); }

    Group at(Wire.Network network, int channel) { return lookup(network, "ch", Integer.toString(channel)); }

    private Group byId(Wire.Network network, String id) { return lookup(network, "gid", id); }

    private Group lookup(Wire.Network network, String column, String value) {
        try (Cursor c = db().rawQuery(SELECT + " AND " + column + "=?", new String[]{network.name(), value})) {
            return c.moveToFirst() ? new Group(network, c) : null;
        }
    }

    List<Group> list(Wire.Network network) {
        List<Group> groups = new ArrayList<>();
        try (Cursor c = db().rawQuery(SELECT + " ORDER BY name", new String[]{network.name()})) {
            while (c.moveToNext()) groups.add(new Group(network, c));
        }
        return groups;
    }

    Group create(RadioSession radio, String name) {
        name = name.trim();
        if (name.isEmpty() || Wire.utf(name).length > NAME_LIMIT) throw new IllegalArgumentException(Text.get(R.string.misc_group_name_limit));
        byte[] id = Reliable.id();
        return saveGroup(radio, Wire.hex(id, 0, id.length), name, radio.self, ACTIVE, null, null);
    }

    private Group saveGroup(RadioSession radio, String id, String name, String admin, int state, byte[] secret, String request) {
        store.restoredGroupChannel(radio.network, id);
        db().execSQL("UPDATE managed_group SET name=?,admin=?,owner=?,state=?,secret=?,request=? WHERE net=? AND gid=?",
                new Object[]{name, admin, radio.self, state, secret, request, radio.network.name(), id});
        return byId(radio.network, id);
    }

    GroupInvite invite(RadioSession radio, Group requested, String target) {
        Group group = requireAdmin(radio, requested);
        if (target != null && !revoked(group, target)) throw new IllegalArgumentException(Text.get(R.string.misc_group_pick_revoked));
        long now = System.currentTimeMillis();
        if (radio.publicKey.length != 32) throw new IllegalArgumentException(Text.get(R.string.misc_group_admin_key_missing));
        byte[] token = GroupInvite.newSecret();
        db().execSQL("DELETE FROM managed_invite WHERE net=? AND gid=? AND expires<?",
                new Object[]{group.net.name(), group.id, now});
        db().execSQL("INSERT INTO managed_invite(net,gid,digest,expires,target) VALUES(?,?,?,?,?)",
                new Object[]{group.net.name(), group.id, digest(token), now + 86_400_000L, target});
        return new GroupInvite(group.net, group.id, group.admin, token, radio.publicKey);
    }

    Group join(RadioSession radio, GroupInvite invite) {
        if (radio.network != invite.network || radio.self.equals(invite.admin)) throw new IllegalArgumentException(Text.get(R.string.misc_group_invite_other_radio));
        Group existing = byId(radio.network, invite.group);
        if (existing != null && existing.state != ARCHIVE) {
            if (!existing.owner.equals(radio.self) || !existing.admin.equals(invite.admin)) {
                throw new IllegalArgumentException(Text.get(R.string.misc_group_linked_other_radio));
            }
            if (existing.state == ACTIVE) return existing;
        }
        Reliable packet = GroupPacket.join(invite);
        SQLiteDatabase db = db();
        db.beginTransaction();
        try {
            Group group = saveGroup(radio, invite.group, INVITE_PENDING, invite.admin, PENDING, invite.token, packet.key());
            if (existing != null && existing.request != null) stopJob(joinKey(group), invite.admin);
            queue(radio, group, group.admin, joinKey(group), packet, Store.MANAGED_CONFIRM);
            db.setTransactionSuccessful();
            return group;
        } finally { db.endTransaction(); }
    }

    boolean admissionExpired(Group group) {
        if (group.state != PENDING) return false;
        try (Cursor c = db().rawQuery("SELECT done FROM job WHERE id=? AND peer=?",
                new String[]{joinKey(group), group.admin})) {
            return c.moveToFirst() && c.getInt(0) != 0;
        }
    }

    void retryAdmission(RadioSession radio, Group requested) {
        Group group = byId(radio.network, requested.id);
        if (group == null || !radio.self.equals(group.owner) || !admissionExpired(group)
                || !store.retryChat(joinKey(group))) throw new IllegalArgumentException(Text.get(R.string.misc_group_request_closed));
    }

    List<String> members(Group group, boolean includeRevoked) {
        List<String> members = new ArrayList<>();
        try (Cursor c = db().rawQuery("SELECT peer FROM managed_member WHERE net=? AND gid=?"
                        + (includeRevoked ? "" : " AND revoked=0") + " ORDER BY peer", args(group))) {
            while (c.moveToNext()) members.add(c.getString(0));
        }
        return members;
    }

    /**
     * Removes a member. On the owner's radio it takes effect at once; an admin's radio asks the owner's radio,
     * which applies the same hierarchy check before revoking.
     */
    void revoke(RadioSession radio, Group requested, String member) {
        Group group = byId(radio.network, requested.id);
        if (group == null || group.state != ACTIVE || !radio.self.equals(group.owner)) throw new IllegalArgumentException(Text.get(R.string.misc_group_unavailable));
        if (!canRemove(group, radio.self, member)) throw new IllegalArgumentException(Text.get(R.string.misc_group_cannot_remove));
        if (!group.administrator()) {
            request(radio, group, ACT_REMOVE, GroupPacket.author(member));
            return;
        }
        removeMember(radio, group, member);
    }

    private void removeMember(RadioSession radio, Group group, String member) {
        byte[] credential = memberSecret(group, member, false);
        if (credential == null) throw new IllegalArgumentException(Text.get(R.string.misc_group_member_inactive));
        SQLiteDatabase db = db();
        db.beginTransaction();
        try {
            db.execSQL("UPDATE managed_member SET revoked=1, role=0 WHERE net=? AND gid=? AND peer=?",
                    new Object[]{group.net.name(), group.id, member});
            db.delete("job", "net=? AND self=? AND ch=? AND peer=?", new String[]{group.net.name(), group.owner,
                    Integer.toString(group.channel), member});
            control(radio, group, member, signed(REVOKE, Reliable.id(), group.id, new byte[0], credential));
            sendRosterToAll(radio, group);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    // ---- Roles and roster ---------------------------------------------------------------------------------

    static final class Member {
        final String id;
        final int role;
        final boolean revoked, keyChanged, keyPinned;

        Member(String id, int role, boolean revoked, boolean keyChanged, boolean keyPinned) {
            this.id = id; this.role = role; this.revoked = revoked; this.keyChanged = keyChanged; this.keyPinned = keyPinned;
        }
    }

    /** Owner first, then admins, then members. Revoked members are listed only on the owner's radio. */
    List<Member> roster(Group group) {
        List<Member> list = new ArrayList<>();
        if (group.admin.isEmpty()) return list;
        list.add(new Member(group.admin, OWNER, false, false, true));
        if (group.administrator()) {
            try (Cursor c = db().rawQuery("SELECT peer,role,revoked,pubkey FROM managed_member WHERE net=? AND gid=? "
                    + "ORDER BY revoked, role DESC, peer", args(group))) {
                while (c.moveToNext()) {
                    String pinned = c.getString(3), current = store.publicKey(group.net, c.getString(0));
                    list.add(new Member(c.getString(0), c.getInt(1), c.getInt(2) != 0,
                            !pinned.isEmpty() && !current.isEmpty() && !pinned.equalsIgnoreCase(current), !pinned.isEmpty()));
                }
            }
        } else {
            try (Cursor c = db().rawQuery("SELECT peer,role FROM managed_roster WHERE net=? AND gid=? AND peer<>? ORDER BY role DESC, peer",
                    new String[]{group.net.name(), group.id, group.admin})) {
                while (c.moveToNext()) list.add(new Member(c.getString(0), c.getInt(1), false, false, false));
            }
        }
        return list;
    }

    int role(Group group, String peer) {
        if (peer.equals(group.admin)) return OWNER;
        String sql = group.administrator()
                ? "SELECT role FROM managed_member WHERE net=? AND gid=? AND peer=? AND revoked=0"
                : "SELECT role FROM managed_roster WHERE net=? AND gid=? AND peer=?";
        try (Cursor c = db().rawQuery(sql, new String[]{group.net.name(), group.id, peer})) {
            return c.moveToFirst() ? c.getInt(0) : -1;
        }
    }

    /** Hierarchy: the owner removes anyone else, an admin removes plain members, members remove nobody. */
    boolean canRemove(Group group, String actor, String target) {
        if (actor.equals(target)) return false;
        int actorRole = role(group, actor), targetRole = role(group, target);
        if (targetRole < 0 || targetRole == OWNER) return false;
        return actorRole == OWNER || (actorRole == ADMIN && targetRole == MEMBER);
    }

    /**
     * The owner promotes or demotes; an admin may promote a plain member by asking the owner's radio, which checks
     * the roles again. The change reaches every member with the new roster.
     */
    void setRole(RadioSession radio, Group requested, String member, int role) {
        Group asked = byId(radio.network, requested.id);
        if (asked != null && asked.state == ACTIVE && radio.self.equals(asked.owner) && !asked.administrator()) {
            if (role != ADMIN || role(asked, radio.self) != ADMIN || role(asked, member) != MEMBER)
                throw new IllegalArgumentException(Text.get(R.string.misc_group_cannot_promote));
            request(radio, asked, ACT_PROMOTE, GroupPacket.author(member));
            return;
        }
        Group group = requireAdmin(radio, requested);
        if (role != MEMBER && role != ADMIN || memberSecret(group, member, false) == null) throw new IllegalArgumentException(Text.get(R.string.misc_group_member_inactive));
        db().execSQL("UPDATE managed_member SET role=? WHERE net=? AND gid=? AND peer=?",
                new Object[]{role, group.net.name(), group.id, member});
        sendRosterToAll(radio, group);
    }

    /** Accepts a member's new public key after the owner has checked it with them. */
    void acceptKey(RadioSession radio, Group requested, String member) {
        Group group = requireAdmin(radio, requested);
        db().execSQL("UPDATE managed_member SET pubkey=? WHERE net=? AND gid=? AND peer=?",
                new Object[]{store.publicKey(group.net, member), group.net.name(), group.id, member});
    }

    /** Invite created by an admin: the token is registered on the owner's radio, which admits the newcomer. */
    GroupInvite adminInvite(RadioSession radio, Group requested, byte[] ownerKey) {
        Group group = byId(radio.network, requested.id);
        if (group == null || group.state != ACTIVE || role(group, radio.self) != ADMIN) throw new IllegalArgumentException(Text.get(R.string.misc_group_only_admins_invite));
        if (ownerKey == null || ownerKey.length != 32) throw new IllegalArgumentException(Text.get(R.string.misc_group_owner_key_missing));
        byte[] token = GroupInvite.newSecret();
        request(radio, group, ACT_INVITE, token);
        return new GroupInvite(group.net, group.id, group.admin, token, ownerKey);
    }

    /** Leaves the group; the owner's radio is told so it stops delivering and updates the roster. */
    void leave(RadioSession radio, Group requested) {
        Group group = byId(radio.network, requested.id);
        if (group == null || !radio.self.equals(group.owner)) throw new IllegalArgumentException(Text.get(R.string.misc_group_unavailable));
        if (group.administrator()) throw new IllegalArgumentException(Text.get(R.string.misc_group_owner_cannot_leave));
        SQLiteDatabase db = db();
        db.beginTransaction();
        try {
            if (group.state == ACTIVE) request(radio, group, ACT_LEAVE, new byte[0]);
            saveGroup(radio, group.id, group.name, group.admin, ARCHIVE, group.state == ACTIVE ? group.secret : null, null);
            db.delete("managed_roster", "net=? AND gid=?", args(group));
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void requestRoster(RadioSession radio, Group group) {
        if (group.state == ACTIVE && !group.administrator() && radio.self.equals(group.owner)) request(radio, group, ACT_ROSTER, new byte[0]);
    }

    private void request(RadioSession radio, Group group, int action, byte[] argument) {
        byte[] id = Reliable.id();
        queue(radio, group, group.admin, manageKey(id), signed(MANAGE, id, group.id, GroupPacket.manage(action, argument), group.secret),
                Store.MANAGED_CONFIRM);
    }

    private static String manageKey(byte[] id) { return "group-manage:" + Wire.hex(id, 0, id.length); }

    private void receiveManage(RadioSession radio, Group group, String sender, Reliable packet, byte[] credential) throws IOException {
        byte[] data = body(packet, credential);
        int action = data[0];
        if (action == ACT_REMOVE) {
            String target = GroupPacket.author(group.net, data, 1);
            if (canRemove(group, sender, target)) removeMember(radio, group, target);
        } else if (action == ACT_INVITE && role(group, sender) == ADMIN) {
            byte[] token = Arrays.copyOfRange(data, 1, 17);
            db().execSQL("INSERT OR IGNORE INTO managed_invite(net,gid,digest,expires) VALUES(?,?,?,?)",
                    new Object[]{group.net.name(), group.id, digest(token), System.currentTimeMillis() + 86_400_000L});
        } else if (action == ACT_PROMOTE && role(group, sender) == ADMIN) {
            String target = GroupPacket.author(group.net, data, 1);
            if (role(group, target) == MEMBER && memberSecret(group, target, false) != null) {
                db().execSQL("UPDATE managed_member SET role=? WHERE net=? AND gid=? AND peer=?",
                        new Object[]{ADMIN, group.net.name(), group.id, target});
                sendRosterToAll(radio, group);
            }
        } else if (action == ACT_LEAVE) {
            removeMember(radio, group, sender);
        } else if (action == ACT_ROSTER) {
            sendRoster(radio, group, sender, rosterVersion(group));
            sendMetaState(radio, group, sender);
        }
        control(radio, group, sender, signed(ACK, packet.id, group.id, new byte[0], credential));
    }

    private int rosterVersion(Group group) {
        return Math.floorMod(prefs.getInt("roster:" + group.net.name() + ":" + group.id, 0), 256);
    }

    private void sendRosterToAll(RadioSession radio, Group group) {
        String key = "roster:" + group.net.name() + ":" + group.id;
        int version = Math.floorMod(prefs.getInt(key, 0) + 1, 256);
        prefs.edit().putInt(key, version).apply();
        for (String member : members(group, false)) sendRoster(radio, group, member, version);
    }

    private void sendRoster(RadioSession radio, Group group, String recipient, int version) {
        byte[] secret = memberSecret(group, recipient, false);
        if (secret == null) return;
        List<String> ids = new ArrayList<>();
        List<Integer> roles = new ArrayList<>();
        try (Cursor c = db().rawQuery("SELECT peer,role FROM managed_member WHERE net=? AND gid=? AND revoked=0 ORDER BY peer", args(group))) {
            while (c.moveToNext()) { ids.add(c.getString(0)); roles.add(c.getInt(1)); }
        }
        int pages = Math.max(1, (ids.size() + ROSTER_PAGE - 1) / ROSTER_PAGE);
        for (int page = 0; page < pages; page++) {
            int from = page * ROSTER_PAGE, to = Math.min(ids.size(), from + ROSTER_PAGE);
            byte[] body = GroupPacket.rosterPage(group.net, version, page, pages, ids.subList(from, to), roles.subList(from, to));
            control(radio, group, recipient, signed(ROSTER, Reliable.id(), group.id, body, secret));
        }
    }

    /** Collects roster pages of one version; the stored roster is replaced only when every page has arrived. */
    private void receiveRoster(Group group, byte[] data) {
        if (data.length < 3) return;
        int version = Wire.u(data[0]), page = Wire.u(data[1]), pages = Wire.u(data[2]);
        int entry = GroupPacket.idLength(group.net) + 1;
        if (pages == 0 || pages > 4 || page >= pages || (data.length - 3) % entry != 0) return;
        String key = group.net.name() + ":" + group.id;
        Integer known = rosterVersions.get(key);
        byte[][] collected = rosterPages.get(key);
        if (known == null || known != version || collected == null || collected.length != pages) {
            collected = new byte[pages][];
            rosterPages.put(key, collected);
            rosterVersions.put(key, version);
        }
        collected[page] = data;
        for (byte[] part : collected) if (part == null) return;
        SQLiteDatabase db = db();
        db.beginTransaction();
        try {
            db.delete("managed_roster", "net=? AND gid=?", args(group));
            for (byte[] part : collected) {
                for (int at = 3; at + entry <= part.length; at += entry) {
                    int role = Wire.u(part[at + entry - 1]);
                    db.execSQL("INSERT OR REPLACE INTO managed_roster(net,gid,peer,role) VALUES(?,?,?,?)",
                            new Object[]{group.net.name(), group.id, GroupPacket.author(group.net, part, at), role == ADMIN ? ADMIN : MEMBER});
                }
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
        rosterPages.remove(key);
    }

    /** True when the radio now reports a different public key than the one pinned at admission. */
    private boolean keyChanged(Group group, String member) {
        try (Cursor c = db().rawQuery("SELECT pubkey FROM managed_member WHERE net=? AND gid=? AND peer=?",
                new String[]{group.net.name(), group.id, member})) {
            if (!c.moveToFirst()) return false;
            String pinned = c.getString(0), current = store.publicKey(group.net, member);
            if (pinned.isEmpty() && !current.isEmpty()) {
                // Trust on first use: the key becomes known after admission (Meshtastic NodeInfo arrives later).
                db().execSQL("UPDATE managed_member SET pubkey=? WHERE net=? AND gid=? AND peer=?",
                        new Object[]{current, group.net.name(), group.id, member});
                return false;
            }
            return !pinned.isEmpty() && !current.isEmpty() && !pinned.equalsIgnoreCase(current);
        }
    }

    void send(RadioSession radio, Group group, String message) {
        if (group == null || group.state != ACTIVE || !group.owner.equals(radio.self)) {
            throw new IllegalArgumentException(Text.get(R.string.misc_group_no_access));
        }
        byte[] text = Wire.utf(message);
        if (text.length == 0 || text.length > TEXT_LIMIT) throw new IllegalArgumentException(Text.get(R.string.misc_group_text_limit));
        byte[] id = Reliable.id();
        if (group.administrator()) publish(radio, group, radio.self, id, text);
        else {
            Reliable packet = signed(SUBMIT, id, group.id, text, group.secret);
            String chatId = chatKey(group, id);
            Store.Chat chat = chat(radio, group, chatId, radio.self, text, "Na fila • aguardando administrador"); // chave interna
            store.queue(chat, java.util.Collections.singletonList(job(radio, group, group.admin, chatId, packet, Store.MANAGED_CONFIRM)));
        }
    }

    void receive(RadioSession radio, String sender, Reliable packet) throws IOException {
        Group group = byId(radio.network, GroupPacket.group(packet));
        if (group == null || !group.owner.equals(radio.self)) return;
        if (group.administrator()) receiveAdmin(radio, group, sender, packet);
        else if (sender.equals(group.admin)) receiveMember(radio, group, packet);
    }

    private void receiveAdmin(RadioSession radio, Group group, String sender, Reliable packet) throws IOException {
        if (packet.type == JOIN) {
            admit(radio, group, sender, packet);
            return;
        }
        byte[] credential = memberSecret(group, sender, false);
        if (credential == null) {
            // A member that already left keeps retrying its request until the owner's radio acknowledges it.
            byte[] former = packet.type == MANAGE ? memberSecret(group, sender, true) : null;
            if (former != null) {
                body(packet, former);
                control(radio, group, sender, signed(ACK, packet.id, group.id, new byte[0], former));
            }
            return;
        }
        // A node whose radio key no longer matches the pinned key is held until the owner accepts the new key.
        if (keyChanged(group, sender)) return;
        if (packet.type == MANAGE) {
            receiveManage(radio, group, sender, packet, credential);
        } else if (packet.type == SUBMIT) {
            byte[] text = body(packet, credential);
            String id = chatKey(group, packet.id);
            if (store.chat(id) == null && !store.isHidden(id)) publish(radio, group, sender, packet.id, text);
            else if (finished(id)) control(radio, group, sender, signed(ACK, packet.id, group.id, new byte[0], credential));
        } else if (packet.type == ACK) {
            body(packet, credential);
            confirm(radio, group, sender, packet.id);
        } else if (packet.type == META) {
            // An admin sets a tag or pins a message: the owner checks the role, keeps it and tells every member.
            byte[] data = body(packet, credential);
            if (canEditMeta(group, sender) && applyMeta(group, data)) broadcastMeta(radio, group, data);
            control(radio, group, sender, signed(ACK, packet.id, group.id, new byte[0], credential));
        } else if (packet.type == REACT) {
            // A member's reaction: kept here and passed on to the others. The author is the member who signed it.
            byte[] data = body(packet, credential);
            String emoji = GroupPacket.reactionEmoji(group.net, data);
            if (emoji != null) {
                byte[] own = GroupPacket.reaction(group.net, data, sender, emoji);
                applyReaction(radio, group, own, sender, emoji);
                forwardReaction(radio, group, sender, own);
            }
            control(radio, group, sender, signed(ACK, packet.id, group.id, new byte[0], credential));
        }
    }

    private void admit(RadioSession radio, Group group, String sender, Reliable packet) {
        if (sender.equals(group.admin) || !BackupJson.validNode(radio.network, sender)) return;
        byte[] token = Arrays.copyOfRange(packet.content, 8, packet.content.length);
        String hash = digest(token);
        String used, target;
        try (Cursor c = db().rawQuery("SELECT used_by,target FROM managed_invite WHERE net=? AND gid=? AND digest=? AND expires>=?",
                new String[]{group.net.name(), group.id, hash, Long.toString(System.currentTimeMillis())})) {
            if (!c.moveToFirst()) return;
            used = c.getString(0);
            target = c.getString(1);
        }
        byte[] active = memberSecret(group, sender, false);
        boolean targeted = sender.equals(target);
        boolean denied = target != null && !targeted || used != null && !used.equals(sender)
                || active == null && (used != null || (!targeted && revoked(group, sender))
                || members(group, false).size() >= MAX_MEMBERS);
        if (denied) {
            control(radio, group, sender, signed(DENY, packet.id, group.id, new byte[0], token));
            return;
        }
        SQLiteDatabase database = db();
        database.beginTransaction();
        try {
            byte[] credential = active == null ? GroupInvite.newSecret() : active;
            // The key the radio holds for this node is pinned now; a later change suspends the member until the owner accepts it.
            if (active == null) database.execSQL("INSERT OR REPLACE INTO managed_member(net,gid,peer,secret,role,pubkey) VALUES(?,?,?,?,0,?)",
                    new Object[]{group.net.name(), group.id, sender, credential, store.publicKey(group.net, sender)});
            if (used == null) database.execSQL("UPDATE managed_invite SET used_by=? WHERE net=? AND gid=? AND digest=?",
                    new Object[]{sender, group.net.name(), group.id, hash});
            control(radio, group, sender, signed(GRANT, packet.id, group.id, Wire.join(credential, Wire.utf(group.name)), token));
            if (active == null) {
                sendRosterToAll(radio, group);
                sendMetaState(radio, group, sender);
            }
            database.setTransactionSuccessful();
        } finally { database.endTransaction(); }
    }

    private void receiveMember(RadioSession radio, Group group, Reliable packet) throws IOException {
        if (group.state == PENDING && group.request.equals(packet.key()) && (packet.type == GRANT || packet.type == DENY)) {
            byte[] data = body(packet, group.secret);
            SQLiteDatabase db = db();
            db.beginTransaction();
            try {
                if (packet.type == GRANT) saveGroup(radio, group.id, Wire.str(Arrays.copyOfRange(data, 16, data.length)),
                        group.admin, ACTIVE, Arrays.copyOf(data, 16), null);
                else saveGroup(radio, group.id, INVITE_REFUSED, group.admin, ARCHIVE, null, null);
                stopJob(joinKey(group), group.admin);
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
            return;
        }
        if (group.state != ACTIVE) return;
        if (packet.type == POST) {
            byte[] data = body(packet, group.secret);
            String author = author(group.net, data);
            String id = chatKey(group, packet.id);
            if (author.equals(radio.self) || store.isHidden(id)) return;
            store.putIncoming(chat(radio, group, id, author, Arrays.copyOfRange(data, 6, data.length), "Recebida no grupo fechado")); // chave interna
            control(radio, group, group.admin, signed(ACK, packet.id, group.id, new byte[0], group.secret));
        } else if (packet.type == ROSTER) {
            receiveRoster(group, body(packet, group.secret));
        } else if (packet.type == META) {
            applyMeta(group, body(packet, group.secret));
        } else if (packet.type == REACT) {
            byte[] data = body(packet, group.secret);
            String emoji = GroupPacket.reactionEmoji(group.net, data);
            if (emoji != null) applyReaction(radio, group, data, GroupPacket.author(group.net, data, 8), emoji);
        } else if (packet.type == ACK) {
            body(packet, group.secret);
            stopJob(manageKey(packet.id), group.admin);
            String id = chatKey(group, packet.id);
            Store.Chat chat = store.chat(id);
            if (chat != null && chat.outgoing && radio.self.equals(chat.author)) {
                stopJob(id, group.admin);
                store.status(id, "Entregue aos membros cadastrados"); // chave interna
                store.markDelivery(id, 2, radio.packetHops, radio.packetRssi, radio.packetSnr, radio.packetHops > 0 ? radio.packetRoute : "");
            }
        } else if (packet.type == REVOKE) {
            body(packet, group.secret);
            SQLiteDatabase db = db();
            db.beginTransaction();
            try {
                saveGroup(radio, group.id, group.name, group.admin, REVOKED, null, null);
                db.delete("job", "net=? AND self=? AND ch=?", new String[]{group.net.name(), group.owner,
                        Integer.toString(group.channel)});
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
        }
    }

    private void publish(RadioSession radio, Group group, String author, byte[] id, byte[] text) {
        String chatId = chatKey(group, id);
        byte[] payload = Wire.join(GroupPacket.author(author), text);
        SQLiteDatabase db = db();
        db.beginTransaction();
        try {
            List<String> recipients = members(group, false);
            recipients.remove(author);
            for (java.util.Iterator<String> it = recipients.iterator(); it.hasNext(); ) if (keyChanged(group, it.next())) it.remove();
            boolean outgoing = radio.self.equals(author);
            if (!store.putIncoming(chat(radio, group, chatId, author, text, outgoing ? "Na fila" : "Recebida pelo administrador"))) return; // chave interna
            for (String recipient : recipients) {
                byte[] secret = memberSecret(group, recipient, false);
                queue(radio, group, recipient, chatId, signed(POST, id, group.id, payload, secret), Store.MANAGED_CONFIRM);
                store.expect(chatId, recipient);
            }
            if (recipients.isEmpty()) {
                if (outgoing) store.status(chatId, "Salva no histórico · grupo sem outros membros"); // chave interna
                else acknowledgeOrigin(radio, group, chatId, author, id);
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private void confirm(RadioSession radio, Group group, String sender, byte[] messageId) {
        String id = chatKey(group, messageId);
        Store.Chat chat = store.chat(id);
        if (chat == null || !store.receipts(id, false).contains(sender)) return;
        SQLiteDatabase db = db();
        db.beginTransaction();
        try {
            db.execSQL("UPDATE receipt SET time=? WHERE id=? AND peer=?",
                    new Object[]{System.currentTimeMillis(), id, sender});
            stopJob(id, sender);
            if (store.allConfirmed(id)) acknowledgeOrigin(radio, group, id, chat.author, messageId);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private boolean finished(String id) {
        Store.Chat chat = store.chat(id);
        return chat != null && chat.delivery == 2;
    }

    private void acknowledgeOrigin(RadioSession radio, Group group, String id, String author, byte[] packetId) {
        store.markDelivery(id, 2, radio.packetHops, radio.packetRssi, radio.packetSnr, radio.packetHops > 0 ? radio.packetRoute : "");
        store.status(id, "Entregue aos membros cadastrados"); // chave interna
        byte[] key = memberSecret(group, author, false);
        if (key != null) control(radio, group, author, signed(ACK, packetId, group.id, new byte[0], key));
    }

    private Store.Chat chat(RadioSession radio, Group group, String id, String author, byte[] text, String state) {
        return new Store.Chat(id, group.net, BROADCAST, group.channel, author, Wire.str(text), null, author.equals(radio.self),
                System.currentTimeMillis(), state, group.id, null, author.equals(radio.self) ? -1 : radio.packetHops, 0)
                .received(author.equals(radio.self) ? null : radio.packetRssi, author.equals(radio.self) ? null : radio.packetSnr,
                        author.equals(radio.self) ? "" : radio.packetRoute);
    }

    // ---- Member tags and pinned messages ----------------------------------------------------------------------

    static final int MAX_PINS = 3;

    static final class Pin {
        final String chatId, author, excerpt;
        final long time;
        Pin(String chatId, String author, String excerpt, long time) {
            this.chatId = chatId; this.author = author; this.excerpt = excerpt; this.time = time;
        }
    }

    /** Member tags of a group ("Técnico", "Supervisor"…): node ID to tag. */
    java.util.Map<String, String> tags(Group group) {
        java.util.Map<String, String> found = new java.util.HashMap<>();
        try (Cursor c = db().rawQuery("SELECT key,value FROM managed_meta WHERE net=? AND gid=? AND key LIKE 'tag:%'", args(group))) {
            while (c.moveToNext()) found.put(c.getString(0).substring(4), c.getString(1));
        }
        return found;
    }

    /** Pinned messages, newest first (at most {@link #MAX_PINS}). */
    List<Pin> pins(Group group) {
        List<Pin> found = new ArrayList<>();
        try (Cursor c = db().rawQuery("SELECT key,value,time FROM managed_meta WHERE net=? AND gid=? AND key LIKE 'pin:%' ORDER BY time DESC",
                args(group))) {
            while (c.moveToNext()) {
                String value = c.getString(1);
                int cut = value.indexOf('\n');
                found.add(new Pin(chatKey(group, Wire.fromHex(c.getString(0).substring(4))), cut < 0 ? "" : value.substring(0, cut),
                        cut < 0 ? value : value.substring(cut + 1), c.getLong(2)));
            }
        }
        return found;
    }

    boolean pinned(Group group, String chatId) {
        byte[] id = messageId(group, chatId);
        if (id == null) return false;
        try (Cursor c = db().rawQuery("SELECT 1 FROM managed_meta WHERE net=? AND gid=? AND key=?",
                new String[]{group.net.name(), group.id, "pin:" + Wire.hex(id, 0, id.length)})) {
            return c.moveToFirst();
        }
    }

    /** The owner and the admins set tags, pin messages and call "@todos". */
    boolean canEditMeta(Group group, String actor) {
        int role = role(group, actor);
        return role == OWNER || role == ADMIN;
    }

    void setTag(RadioSession radio, Group requested, String member, String tag) {
        Group group = activeHere(radio, requested);
        if (!canEditMeta(group, radio.self)) throw new IllegalArgumentException(Text.get(R.string.misc_group_only_admins_tag));
        submitMeta(radio, group, GroupPacket.metaTag(group.net, member, tag));
    }

    void pin(RadioSession radio, Group requested, Store.Chat chat, boolean on) {
        Group group = activeHere(radio, requested);
        if (!canEditMeta(group, radio.self)) throw new IllegalArgumentException(Text.get(R.string.misc_group_only_admins_pin));
        byte[] id = messageId(group, chat.id);
        if (id == null) throw new IllegalArgumentException(Text.get(R.string.misc_group_message_not_in_group));
        submitMeta(radio, group, on ? GroupPacket.metaPin(group.net, id, chat.author, RadioPackets.readable(chat.body))
                : GroupPacket.metaUnpin(id));
    }

    private Group activeHere(RadioSession radio, Group requested) {
        Group group = byId(radio.network, requested.id);
        if (group == null || group.state != ACTIVE || !radio.self.equals(group.owner)) throw new IllegalArgumentException(Text.get(R.string.misc_group_unavailable));
        return group;
    }

    /** The owner applies and tells every member; an admin applies locally and asks the owner, who confirms. */
    private void submitMeta(RadioSession radio, Group group, byte[] body) {
        applyMeta(group, body);
        if (group.administrator()) { broadcastMeta(radio, group, body); return; }
        byte[] id = Reliable.id();
        queue(radio, group, group.admin, manageKey(id), signed(META, id, group.id, body, group.secret), Store.MANAGED_CONFIRM);
    }

    private byte[] messageId(Group group, String chatId) {
        String prefix = group.net.name() + ":group:" + group.id + ":";
        if (chatId == null || !chatId.startsWith(prefix) || chatId.length() != prefix.length() + 16) return null;
        return Wire.fromHex(chatId.substring(prefix.length()));
    }

    /** Stores a tag or a pin; false when the body is not valid metadata. */
    private boolean applyMeta(Group group, byte[] data) {
        if (data.length < 2) return false;
        int kind = data[0], length = GroupPacket.idLength(group.net);
        long now = System.currentTimeMillis();
        String[] where = {group.net.name(), group.id};
        if (kind == META_TAG && data.length >= 1 + length) {
            String member = GroupPacket.author(group.net, data, 1);
            String tag = Wire.str(Arrays.copyOfRange(data, 1 + length, data.length)).trim();
            if (tag.isEmpty()) db().execSQL("DELETE FROM managed_meta WHERE net=? AND gid=? AND key=?", new Object[]{where[0], where[1], "tag:" + member});
            else db().execSQL("INSERT OR REPLACE INTO managed_meta(net,gid,key,value,time) VALUES(?,?,?,?,?)",
                    new Object[]{where[0], where[1], "tag:" + member, tag, now});
            return true;
        }
        if (kind == META_PIN && data.length >= 9 + length) {
            String id = Wire.hex(data, 1, 8), author = GroupPacket.author(group.net, data, 9);
            String excerpt = Wire.str(Arrays.copyOfRange(data, 9 + length, data.length));
            db().execSQL("INSERT OR REPLACE INTO managed_meta(net,gid,key,value,time) VALUES(?,?,?,?,?)",
                    new Object[]{where[0], where[1], "pin:" + id, author + "\n" + excerpt, now});
            // Keeps the newest pins only.
            db().execSQL("DELETE FROM managed_meta WHERE net=? AND gid=? AND key LIKE 'pin:%' AND key NOT IN "
                    + "(SELECT key FROM managed_meta WHERE net=? AND gid=? AND key LIKE 'pin:%' ORDER BY time DESC LIMIT " + MAX_PINS + ")",
                    new Object[]{where[0], where[1], where[0], where[1]});
            return true;
        }
        if (kind == META_UNPIN && data.length >= 9) {
            db().execSQL("DELETE FROM managed_meta WHERE net=? AND gid=? AND key=?", new Object[]{where[0], where[1], "pin:" + Wire.hex(data, 1, 8)});
            return true;
        }
        return false;
    }

    private void broadcastMeta(RadioSession radio, Group group, byte[] body) {
        for (String member : members(group, false)) {
            byte[] secret = memberSecret(group, member, false);
            if (secret != null) control(radio, group, member, signed(META, Reliable.id(), group.id, body, secret));
        }
    }

    /** Tags and pins for a member that just joined or asked to sync the group. */
    private void sendMetaState(RadioSession radio, Group group, String recipient) {
        byte[] secret = memberSecret(group, recipient, false);
        if (secret == null) return;
        for (java.util.Map.Entry<String, String> tag : tags(group).entrySet()) {
            control(radio, group, recipient, signed(META, Reliable.id(), group.id, GroupPacket.metaTag(group.net, tag.getKey(), tag.getValue()), secret));
        }
        List<Pin> pins = pins(group);
        for (int i = pins.size() - 1; i >= 0; i--) {
            Pin pin = pins.get(i);
            byte[] id = messageId(group, pin.chatId);
            if (id != null) control(radio, group, recipient, signed(META, Reliable.id(), group.id,
                    GroupPacket.metaPin(group.net, id, pin.author, pin.excerpt), secret));
        }
    }

    // ---- Reactions ----------------------------------------------------------------------------------------------

    /**
     * Sends the own reaction to a group message (an empty emoji takes it back). A member sends it to the owner's
     * radio, which confirms it and passes it on to the other members; the owner sends it to every member.
     */
    void react(RadioSession radio, Group requested, Store.Chat chat, String emoji) {
        if (requested == null) throw new IllegalArgumentException(Text.get(R.string.misc_group_unavailable));
        Group group = activeHere(radio, requested);
        byte[] message = messageId(group, chat.id);
        if (message == null) throw new IllegalArgumentException(Text.get(R.string.misc_group_message_not_in_group));
        byte[] body = GroupPacket.reaction(group.net, message, radio.self, emoji);
        if (group.administrator()) {
            forwardReaction(radio, group, radio.self, body);
            return;
        }
        byte[] id = Reliable.id();
        queue(radio, group, group.admin, manageKey(id), signed(REACT, id, group.id, body, group.secret), Store.MANAGED_CONFIRM);
    }

    /** Passes a reaction on to every active member except the one who made it. */
    private void forwardReaction(RadioSession radio, Group group, String author, byte[] body) {
        for (String member : members(group, false)) {
            if (member.equals(author) || keyChanged(group, member)) continue;
            byte[] secret = memberSecret(group, member, false);
            if (secret != null) control(radio, group, member, signed(REACT, Reliable.id(), group.id, body, secret));
        }
    }

    /** Shows someone else's reaction on the message it points at, when that message is in this phone's history. */
    private void applyReaction(RadioSession radio, Group group, byte[] body, String author, String emoji) {
        if (author.equals(radio.self)) return;
        String chatId = chatKey(group, Arrays.copyOf(body, 8));
        if (store.chat(chatId) != null) store.putReaction(chatId, author, emoji, System.currentTimeMillis());
    }

    private Group requireAdmin(RadioSession radio, Group requested) {
        Group group = byId(radio.network, requested.id);
        if (group == null || !group.administrator() || !radio.self.equals(group.owner)) {
            throw new IllegalArgumentException(Text.get(R.string.misc_group_use_admin_radio));
        }
        return group;
    }

    private byte[] memberSecret(Group group, String member, boolean includeRevoked) {
        try (Cursor c = db().rawQuery("SELECT secret FROM managed_member WHERE net=? AND gid=? AND peer=?"
                + (includeRevoked ? "" : " AND revoked=0"), new String[]{group.net.name(), group.id, member})) {
            return c.moveToFirst() ? c.getBlob(0) : null;
        }
    }

    boolean revoked(Group group, String member) {
        return memberSecret(group, member, false) == null && memberSecret(group, member, true) != null;
    }

    private static String[] args(Group group) { return new String[]{group.net.name(), group.id}; }
    private static String chatKey(Group group, byte[] id) {
        return group.net.name() + ":group:" + group.id + ":" + Wire.hex(id, 0, id.length);
    }
    private static String joinKey(Group group) { return group.net.name() + ":join:" + group.id + ":" + group.request; }

    private void stopJob(String id, String peer) {
        db().delete("job", "id=? AND peer=?", new String[]{id, peer});
    }

    private void control(RadioSession radio, Group group, String peer, Reliable packet) {
        byte[] nonce = Reliable.id();
        queue(radio, group, peer, "group-control:" + Wire.hex(nonce, 0, nonce.length), packet, Store.SEND_ONCE);
    }

    private void queue(RadioSession radio, Group group, String peer, String id, Reliable packet, int mode) {
        store.enqueue(job(radio, group, peer, id, packet, mode));
    }

    private Store.Job job(RadioSession radio, Group group, String peer, String id, Reliable packet, int mode) {
        return new Store.Job(id, group.net, peer, group.channel, radio.self, UNITY, packet.encode(), mode,
                0, mode == Store.SEND_ONCE ? 1 : prefs.getInt("tries", 4), prefs.getInt("period", 45) * 1000L, System.currentTimeMillis());
    }
}
