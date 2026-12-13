// SPDX-License-Identifier: GPL-3.0-only
// JNI bridge to Codec 2 (LGPL-2.1): whole clips in one call, one codec state per call.
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "codec2.h"

JNIEXPORT jbyteArray JNICALL
Java_org_meshunity_app_Codec2_encode(JNIEnv *env, jclass type, jint mode, jshortArray pcm) {
    struct CODEC2 *c2 = codec2_create(mode);
    if (c2 == NULL) return NULL;
    int samples = codec2_samples_per_frame(c2), bytes = codec2_bytes_per_frame(c2);
    jsize length = (*env)->GetArrayLength(env, pcm);
    int frames = length / samples;
    jbyteArray out = (*env)->NewByteArray(env, frames * bytes);
    if (out == NULL || frames == 0) { codec2_destroy(c2); return out; }
    jshort *in = (*env)->GetShortArrayElements(env, pcm, NULL);
    unsigned char *bits = malloc((size_t) frames * bytes);
    for (int i = 0; i < frames; i++) codec2_encode(c2, bits + i * bytes, in + i * samples);
    (*env)->ReleaseShortArrayElements(env, pcm, in, JNI_ABORT);
    (*env)->SetByteArrayRegion(env, out, 0, frames * bytes, (const jbyte *) bits);
    free(bits);
    codec2_destroy(c2);
    return out;
}

JNIEXPORT jshortArray JNICALL
Java_org_meshunity_app_Codec2_decode(JNIEnv *env, jclass type, jint mode, jbyteArray data) {
    struct CODEC2 *c2 = codec2_create(mode);
    if (c2 == NULL) return NULL;
    int samples = codec2_samples_per_frame(c2), bytes = codec2_bytes_per_frame(c2);
    jsize length = (*env)->GetArrayLength(env, data);
    int frames = length / bytes;
    jshortArray out = (*env)->NewShortArray(env, frames * samples);
    if (out == NULL || frames == 0) { codec2_destroy(c2); return out; }
    jbyte *in = (*env)->GetByteArrayElements(env, data, NULL);
    short *speech = malloc((size_t) frames * samples * sizeof(short));
    for (int i = 0; i < frames; i++) codec2_decode(c2, speech + i * samples, (const unsigned char *) in + i * bytes);
    (*env)->ReleaseByteArrayElements(env, data, in, JNI_ABORT);
    (*env)->SetShortArrayRegion(env, out, 0, frames * samples, speech);
    free(speech);
    codec2_destroy(c2);
    return out;
}

JNIEXPORT jint JNICALL
Java_org_meshunity_app_Codec2_frameBytes(JNIEnv *env, jclass type, jint mode) {
    struct CODEC2 *c2 = codec2_create(mode);
    if (c2 == NULL) return -1;
    int bytes = codec2_bytes_per_frame(c2);
    codec2_destroy(c2);
    return bytes;
}

JNIEXPORT jint JNICALL
Java_org_meshunity_app_Codec2_frameSamples(JNIEnv *env, jclass type, jint mode) {
    struct CODEC2 *c2 = codec2_create(mode);
    if (c2 == NULL) return -1;
    int samples = codec2_samples_per_frame(c2);
    codec2_destroy(c2);
    return samples;
}