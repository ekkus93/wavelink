#include <jni.h>
#include <opus.h>
#include <cstdint>
#include <array>

namespace {
constexpr int kChannels = 2;
constexpr int kMaxPacket = 1275;
constexpr int kMaxSamples = 960;
OpusDecoder* decoder(jlong handle) {
    return reinterpret_cast<OpusDecoder*>(static_cast<intptr_t>(handle));
}
void fail(JNIEnv* env, const char* name, const char* message) {
    jclass type = env->FindClass(name);
    if (type != nullptr) env->ThrowNew(type, message);
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_io_github_ekkus93_wavelink_audio_OpusDecoder_nativeCreate(JNIEnv* env, jobject) {
    int error = OPUS_OK;
    OpusDecoder* handle = opus_decoder_create(48000, kChannels, &error);
    if (handle == nullptr || error != OPUS_OK) {
        if (handle != nullptr) opus_decoder_destroy(handle);
        fail(env, "java/lang/IllegalStateException", "Opus decoder creation failed");
        return 0;
    }
    return static_cast<jlong>(reinterpret_cast<intptr_t>(handle));
}

extern "C" JNIEXPORT jshortArray JNICALL
Java_io_github_ekkus93_wavelink_audio_OpusDecoder_nativeDecode(
    JNIEnv* env, jobject, jlong handle, jbyteArray packet, jint samples) {
    if (handle == 0 || (samples != 480 && samples != 960)) {
        fail(env, "java/lang/IllegalArgumentException", "Invalid decoder or frame size");
        return nullptr;
    }
    std::array<unsigned char, kMaxPacket> bytes{};
    const unsigned char* data = nullptr;
    jsize size = 0;
    if (packet != nullptr) {
        size = env->GetArrayLength(packet);
        if (size < 1 || size > kMaxPacket) {
            fail(env, "java/lang/IllegalArgumentException", "Invalid Opus packet size");
            return nullptr;
        }
        env->GetByteArrayRegion(packet, 0, size, reinterpret_cast<jbyte*>(bytes.data()));
        if (env->ExceptionCheck()) return nullptr;
        data = bytes.data();
        const int duration = opus_packet_get_nb_samples(data, size, 48000);
        if (duration != samples) {
            fail(env, "java/lang/IllegalArgumentException", "Opus packet duration mismatch");
            return nullptr;
        }
    }
    std::array<opus_int16, kMaxSamples * kChannels> pcm{};
    const int decoded = opus_decode(decoder(handle), data, size, pcm.data(), samples, 0);
    if (decoded != samples) {
        fail(env, "java/lang/IllegalArgumentException", "Opus decode failed");
        return nullptr;
    }
    static_assert(sizeof(opus_int16) == sizeof(jshort), "PCM representation");
    jshortArray result = env->NewShortArray(decoded * kChannels);
    if (result == nullptr) return nullptr;
    env->SetShortArrayRegion(result, 0, decoded * kChannels,
                             reinterpret_cast<const jshort*>(pcm.data()));
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_ekkus93_wavelink_audio_OpusDecoder_nativeReset(JNIEnv* env, jobject, jlong handle) {
    if (handle == 0 || opus_decoder_ctl(decoder(handle), OPUS_RESET_STATE) != OPUS_OK)
        fail(env, "java/lang/IllegalStateException", "Opus reset failed");
}

extern "C" JNIEXPORT void JNICALL
Java_io_github_ekkus93_wavelink_audio_OpusDecoder_nativeDestroy(JNIEnv*, jobject, jlong handle) {
    if (handle != 0) opus_decoder_destroy(decoder(handle));
}
