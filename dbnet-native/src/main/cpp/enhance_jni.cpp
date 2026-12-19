// Adapted from nihui/waifu2x-ncnn-vulkan and nihui/realcugan-ncnn-vulkan.
// MIT, Copyright (c) 2019 nihui. See assets/enhancement-notices.txt.
#include <jni.h>
#include <algorithm>
#include <cmath>
#include <memory>
#include <vector>
#include <string>
#include "net.h"
#include "gpu.h"

extern "C" JNIEXPORT jlong JNICALL
Java_eu_kanade_enhance_EnhanceNative_open(JNIEnv* e, jobject, jstring dir, jboolean gpu, jboolean restore) {
    const char* p = e->GetStringUTFChars(dir, nullptr);
    if (!p) return 0;
    std::string path(p);
    e->ReleaseStringUTFChars(dir, p);
    auto net = std::make_unique<ncnn::Net>();
    net->opt.num_threads = 2;
    if (restore) {
        net->opt.use_fp16_packed = false;
        net->opt.use_fp16_storage = false;
        net->opt.use_fp16_arithmetic = false;
        net->opt.use_bf16_storage = false;
        if (!gpu) net->opt.use_packing_layout = false;
    }
#if NCNN_VULKAN
    if (gpu && ncnn::get_gpu_count() < 1) return 0;
    net->opt.use_vulkan_compute = gpu;
#else
    if (gpu) return 0;
#endif
    if (net->load_param((path + "/net.param").c_str()) ||
        net->load_model((path + "/net.bin").c_str())) return 0;
    return reinterpret_cast<jlong>(net.release());
}

extern "C" JNIEXPORT void JNICALL
Java_eu_kanade_enhance_EnhanceNative_close(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<ncnn::Net*>(handle);
}

// One tile per call allows cancellation between tiles without holding Java arrays during GPU work.
extern "C" JNIEXPORT jboolean JNICALL
Java_eu_kanade_enhance_EnhanceNative_tile(JNIEnv* e, jobject, jlong handle, jintArray pixels,
        jint w, jint h, jint x, jint y, jint tw, jint th, jint scale, jintArray dst) {
    if (!handle || w < 1 || h < 1 || w > 512 || h > 512 ||
        x < 0 || y < 0 || x >= w || y >= h || tw < 1 || th < 1 ||
        tw > w-x || th > h-y || (scale != 1 && scale != 2) ||
        e->GetArrayLength(pixels) < w*h || e->GetArrayLength(dst) < tw*th*scale*scale) return false;
    const int pad = scale == 1 ? 28 : 18;
    const int align = scale == 1 ? 4 : 2;
    const int iw = (tw + align-1)/align*align + pad*2;
    const int ih = (th + align-1)/align*align + pad*2;
    std::vector<jint> rgb(w*h);
    e->GetIntArrayRegion(pixels, 0, w*h, rgb.data());
    ncnn::Mat input(iw, ih, 3);
    if (input.empty()) return false;
    for (int q=0; q<3; ++q) {
        float* out = input.channel(q);
        for (int i=0; i<ih; ++i) {
            const auto row = rgb.data() + std::clamp(y+i-pad,0,h-1)*w;
            for (int j=0; j<iw; ++j) {
                const unsigned v = row[std::clamp(x+j-pad,0,w-1)];
                *out++ = ((v >> (16-8*q)) & 255) * (1.f/255.f);
            }
        }
    }
    auto ex = reinterpret_cast<ncnn::Net*>(handle)->create_extractor();
    ncnn::Mat result;
    if (ex.input(scale == 1 ? "Input1" : "in0", input) ||
        ex.extract(scale == 1 ? "Eltwise4" : "out0", result) ||
        result.empty() || result.dims != 3 || result.c != 3 || result.elempack != 1 || result.elemsize != 4u ||
        result.w < tw*scale || result.h < th*scale) return false;
    std::vector<jint> argb(tw*th*scale*scale, 0xff000000);
    for (int q=0; q<3; ++q) {
        for (int i=0; i<th*scale; ++i) {
            const float* row = result.channel(q).row(i);
            for (int j=0; j<tw*scale; ++j) {
                if (!std::isfinite(row[j])) return false;
                const int v = int(std::clamp(row[j], 0.f, 1.f) * 255.f + 0.5f);
                argb[i*tw*scale+j] |= v << (16-8*q);
            }
        }
    }
    e->SetIntArrayRegion(dst, 0, static_cast<jsize>(argb.size()), argb.data());
    return true;
}
