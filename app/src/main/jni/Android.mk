# Codec 2 (LGPL-2.1, see codec2/COPYING): only the speech codec, modes 1300 and 700C.
LOCAL_PATH := $(call my-dir)

include $(CLEAR_VARS)
LOCAL_MODULE := meshunity-codec2
LOCAL_SRC_FILES := codec2_jni.c \
    codec2/codebook.c \
    codec2/codebookd.c \
    codec2/codebookge.c \
    codec2/codebookjmv.c \
    codec2/codebooknewamp1.c \
    codec2/codebooknewamp1_energy.c \
    codec2/codec2.c \
    codec2/codec2_fft.c \
    codec2/interp.c \
    codec2/kiss_fft.c \
    codec2/kiss_fftr.c \
    codec2/lpc.c \
    codec2/lsp.c \
    codec2/mbest.c \
    codec2/newamp1.c \
    codec2/nlp.c \
    codec2/pack.c \
    codec2/phase.c \
    codec2/postfilter.c \
    codec2/quantise.c \
    codec2/sine.c
LOCAL_C_INCLUDES := $(LOCAL_PATH)/codec2
LOCAL_CFLAGS := -O2 -DCODEC2_MODE_EN_DEFAULT=0 -DCODEC2_MODE_1300_EN=1 -DCODEC2_MODE_700C_EN=1 \
    -Wno-unused-variable -Wno-unused-function -Wno-unused-but-set-variable -Wno-implicit-function-declaration
LOCAL_LDLIBS := -lm
# Android 15+ devices may use 16 KB memory pages.
LOCAL_LDFLAGS := -Wl,-z,max-page-size=16384
include $(BUILD_SHARED_LIBRARY)