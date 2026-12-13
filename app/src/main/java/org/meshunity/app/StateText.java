package org.meshunity.app;

import android.content.Context;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shows a message state in the app's language.
 *
 * The service stores message states in Portuguese in the database, and the code compares them with startsWith and
 * equals, so the stored text is an internal key and never changes. Only what the screen shows is translated here: each
 * known state is a pattern whose groups become the placeholders of a string resource. A state that matches nothing is
 * shown as it is.
 */
final class StateText {
    private static final Object[][] RULES = {
            {"Na fila", R.string.state_queued},
            {"Na fila · canal Mesh Unity", R.string.state_queued_app_channel},
            {"Na fila • nova tentativa", R.string.state_queued_retry},
            {"Na fila • aguardando administrador", R.string.state_queued_admin},
            {"Recebida", R.string.state_received},
            {"Recebida pelo app", R.string.state_received_app},
            {"Recebida pelo canal Mesh Unity", R.string.state_received_app_channel},
            {"Recebida no grupo", R.string.state_received_group},
            {"Recebida no grupo fechado", R.string.state_received_closed_group},
            {"Recebida pelo administrador", R.string.state_received_admin},
            {"Recuperada do histórico", R.string.state_recovered},
            {"Recebida via gateway (.+)", R.string.state_received_gateway},
            {"Recebida por (\\d+) de (\\d+)", R.string.state_received_by},
            {"Aceita pelo rádio", R.string.state_accepted_radio},
            {"Aceita pelo rádio • aguardando confirmação", R.string.state_accepted_radio_waiting},
            {"Confirmada pelo rádio de destino", R.string.state_confirmed_radio},
            {"Confirmada pelo rádio • aguardando app", R.string.state_confirmed_radio_waiting},
            {"Enviada pelo canal Mesh Unity • aguardando app", R.string.state_sent_app_channel},
            {"Enviada • aguardando confirmação do grupo", R.string.state_sent_group_waiting},
            {"Enviada • aguardando confirmações do grupo", R.string.state_sent_group_waiting_many},
            {"Enviada • aguardando confirmação da imagem", R.string.state_sent_image_waiting},
            {"Enviada • aguardando confirmação do áudio", R.string.state_sent_voice_waiting},
            {"Envio parcial • aguardando confirmação da imagem", R.string.state_partial_image_waiting},
            {"Envio parcial • aguardando confirmação do áudio", R.string.state_partial_voice_waiting},
            {"Fragmentos aceitos pelo rádio", R.string.state_fragments_accepted},
            {"Envio de voz incompleto", R.string.state_voice_incomplete_sent},
            {"Entregue aos membros cadastrados", R.string.state_delivered_members},
            {"Salva no histórico · grupo sem outros membros", R.string.state_saved_alone},
            {"Sem ACK do rádio • nova tentativa programada", R.string.state_no_ack_retry},
            {"Nova tentativa programada", R.string.state_retry_scheduled},
            {"Canal ocupado • nova tentativa em breve", R.string.state_channel_busy},
            {"Substituída por nova tentativa", R.string.state_replaced},
            {"Envio cancelado", R.string.state_cancelled},
            {"Envio sem confirmação", R.string.state_sent_unconfirmed},
            {"Tentativas encerradas • sem confirmação", R.string.state_gave_up},
            {"Tentativas encerradas • o contato não voltou", R.string.state_gave_up_contact},
            {"Tentativas encerradas • imagem sem confirmação", R.string.state_gave_up_image},
            {"Tentativas encerradas • áudio sem confirmação", R.string.state_gave_up_voice},
            {"Imagem guardada • reenvia quando o contato voltar", R.string.state_image_kept},
            {"Áudio guardado • reenvia quando o contato voltar", R.string.state_voice_kept},
            {"Contato voltou • reenviando áudio \\((\\d+)/3\\)", R.string.state_contact_back},
            {"Sem confirmação direta · tentando pelo canal Mesh Unity", R.string.state_trying_app_channel},
            {"Não entregue · o contato precisa salvar você no rádio dele", R.string.state_not_delivered_save},
            {"Envio de voz interrompido", R.string.state_voice_interrupted},
            {"Enviando voz • (\\d+)/(\\d+)", R.string.state_sending_voice},
            {"Enviando imagem • (\\d+)/(\\d+)", R.string.state_sending_image},
            {"Recebendo voz • (\\d+)/(\\d+)", R.string.state_receiving_voice},
            {"Recebendo voz • (\\d+)/(\\d+) • faltam cerca de (\\d+) s", R.string.state_receiving_voice_left},
            {"Imagem chegando • (\\d+)/(\\d+) fragmentos", R.string.state_receiving_image},
            {"Imagem chegando • (\\d+)/(\\d+) fragmentos • faltam cerca de (\\d+) s", R.string.state_receiving_image_left},
            {"Voz incompleta • (\\d+)/(\\d+) fragmentos", R.string.state_voice_incomplete},
            {"Voz incompleta", R.string.state_voice_incomplete_plain},
            {"Imagem entregue no destino", R.string.state_image_delivered},
            {"Imagem entregue aos membros cadastrados", R.string.state_image_delivered_members},
            {"Áudio entregue no destino", R.string.state_audio_delivered},
            {"Áudio entregue aos membros cadastrados", R.string.state_audio_delivered_members},
            {"Importada do histórico", R.string.state_imported},
            {"Imagem incompleta • (\\d+)/(\\d+) fragmentos", R.string.state_image_incomplete},
            {"Voz na fila • (\\d+) fragmentos", R.string.state_voice_queued},
            {"Imagem na fila • (\\d+) fragmentos", R.string.state_image_queued},
            {"Voz recebida", R.string.state_voice_received},
            {"Imagem recebida", R.string.state_image_received},
            {"Voz parcial • (\\d+)/(\\d+) fragmentos", R.string.state_voice_partial},
            {"Enviando pelo gateway (.+)", R.string.state_gateway_sending},
            {"Com o gateway (.+) • aguardando entrega", R.string.state_gateway_waiting},
            {"Entregue pelo gateway (.+)", R.string.state_gateway_delivered},
            {"O gateway (.+) não confirmou a entrega", R.string.state_gateway_failed},
            {"Recusada pelo gateway (.+)", R.string.state_gateway_refused},
            {"O gateway não respondeu", R.string.state_gateway_silent},
    };
    private static final Pattern[] PATTERNS = new Pattern[RULES.length];

    static {
        for (int i = 0; i < RULES.length; i++) PATTERNS[i] = Pattern.compile((String) RULES[i][0]);
    }

    private StateText() {}

    /** The state as the screen shows it; Portuguese is shown exactly as stored. */
    static String show(Context context, String state) {
        if (state == null || state.isEmpty() || "pt".equals(context.getResources().getConfiguration().getLocales().get(0).getLanguage()))
            return state;
        for (int i = 0; i < RULES.length; i++) {
            Matcher match = PATTERNS[i].matcher(state);
            if (!match.matches()) continue;
            Object[] args = new Object[match.groupCount()];
            for (int g = 0; g < args.length; g++) args[g] = match.group(g + 1);
            return context.getString((Integer) RULES[i][1], args);
        }
        return state;
    }
}
