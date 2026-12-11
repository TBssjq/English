#include <jni.h>

#include <string>

#include "ai_engine.h"

namespace {

void throw_exception(JNIEnv * environment, const char * class_name, const std::string & message) {
    jclass clazz = environment->FindClass(class_name);
    if (clazz == nullptr) {
        return;
    }
    environment->ThrowNew(clazz, message.c_str());
    environment->DeleteLocalRef(clazz);
}

std::string to_utf8(JNIEnv * environment, jstring value) {
    if (value == nullptr) {
        return std::string();
    }
    const char * chars = environment->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) {
        return std::string();
    }
    std::string result(chars);
    environment->ReleaseStringUTFChars(value, chars);
    return result;
}

// 把原生侧的增量文本转成 byte 数组交给 Kotlin，避免在 JNI 层再拆一次 UTF-8。
class JniTokenSink : public QwenTokenSink {
public:
    JniTokenSink(JNIEnv * environment, jobject sink, jmethodID method)
        : environment_(environment), sink_(sink), method_(method) {}

    bool on_text(const std::string & text) override {
        if (text.empty()) {
            return true;
        }
        jbyteArray array = environment_->NewByteArray(static_cast<jsize>(text.size()));
        if (array == nullptr) {
            return false;
        }
        environment_->SetByteArrayRegion(array, 0, static_cast<jsize>(text.size()),
                                         reinterpret_cast<const jbyte *>(text.data()));
        environment_->CallVoidMethod(sink_, method_, array);
        environment_->DeleteLocalRef(array);
        if (environment_->ExceptionCheck()) {
            environment_->ExceptionClear();
            return false;
        }
        return true;
    }

private:
    JNIEnv * environment_;
    jobject sink_;
    jmethodID method_;
};

jlong bridge_load(JNIEnv * environment, jobject, jstring model_path, jint context_size, jint thread_count) {
    const std::string path = to_utf8(environment, model_path);
    std::string error;
    QwenEngineHandle * handle = qwen_engine_load(path, context_size, thread_count, error);
    if (handle == nullptr) {
        throw_exception(environment, "java/lang/IllegalStateException",
                        error.empty() ? std::string("模型加载失败") : error);
        return 0;
    }
    return reinterpret_cast<jlong>(handle);
}

jstring bridge_generate(JNIEnv * environment, jobject, jlong handle_value, jstring prompt,
                        jint max_tokens, jfloat temperature, jfloat top_p, jint top_k,
                        jfloat repeat_penalty, jint repeat_last_n, jobject sink) {
    auto * handle = reinterpret_cast<QwenEngineHandle *>(handle_value);
    if (handle == nullptr) {
        throw_exception(environment, "java/lang/IllegalStateException", "推理句柄已释放");
        return nullptr;
    }
    if (sink == nullptr) {
        throw_exception(environment, "java/lang/IllegalArgumentException", "缺少增量文本接收器");
        return nullptr;
    }
    jclass sink_class = environment->GetObjectClass(sink);
    jmethodID method = environment->GetMethodID(sink_class, "onBytes", "([B)V");
    environment->DeleteLocalRef(sink_class);
    if (method == nullptr) {
        throw_exception(environment, "java/lang/IllegalArgumentException", "增量文本接收器缺少 onBytes 方法");
        return nullptr;
    }

    QwenSampling sampling;
    sampling.max_tokens = max_tokens > 0 ? max_tokens : 256;
    sampling.temperature = temperature;
    sampling.top_p = top_p;
    sampling.top_k = top_k > 0 ? top_k : 40;
    sampling.repeat_penalty = repeat_penalty;
    sampling.repeat_last_n = repeat_last_n;

    JniTokenSink token_sink(environment, sink, method);
    std::string error;
    const bool generated = qwen_engine_generate(handle, to_utf8(environment, prompt), sampling, token_sink, error);
    if (generated || error.empty()) {
        return nullptr;
    }
    return environment->NewStringUTF(error.c_str());
}

void bridge_stop(JNIEnv *, jobject, jlong handle_value) {
    qwen_engine_request_stop(reinterpret_cast<QwenEngineHandle *>(handle_value));
}

void bridge_free(JNIEnv *, jobject, jlong handle_value) {
    qwen_engine_free(reinterpret_cast<QwenEngineHandle *>(handle_value));
}

jint bridge_context_size(JNIEnv *, jobject, jlong handle_value) {
    return qwen_engine_context_size(reinterpret_cast<QwenEngineHandle *>(handle_value));
}

jstring bridge_version(JNIEnv * environment, jobject) {
    const std::string version = qwen_engine_version();
    return environment->NewStringUTF(version.c_str());
}

const JNINativeMethod BRIDGE_METHODS[] = {
    {"nativeLoad", "(Ljava/lang/String;II)J", reinterpret_cast<void *>(bridge_load)},
    {"nativeGenerate",
     "(JLjava/lang/String;IFFIFILcom/ssjq/english/ai/NativeTokenSink;)Ljava/lang/String;",
     reinterpret_cast<void *>(bridge_generate)},
    {"nativeStop", "(J)V", reinterpret_cast<void *>(bridge_stop)},
    {"nativeFree", "(J)V", reinterpret_cast<void *>(bridge_free)},
    {"nativeContextSize", "(J)I", reinterpret_cast<void *>(bridge_context_size)},
    {"nativeVersion", "()Ljava/lang/String;", reinterpret_cast<void *>(bridge_version)},
};

}  // namespace

extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM * virtual_machine, void *) {
    JNIEnv * environment = nullptr;
    if (virtual_machine->GetEnv(reinterpret_cast<void **>(&environment), JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }
    jclass bridge_class = environment->FindClass("com/ssjq/english/ai/NativeLlamaBridge");
    if (bridge_class == nullptr) {
        return JNI_ERR;
    }
    const jint registered = environment->RegisterNatives(
        bridge_class, BRIDGE_METHODS, static_cast<jint>(sizeof(BRIDGE_METHODS) / sizeof(BRIDGE_METHODS[0])));
    environment->DeleteLocalRef(bridge_class);
    if (registered != JNI_OK) {
        return JNI_ERR;
    }
    return JNI_VERSION_1_6;
}
