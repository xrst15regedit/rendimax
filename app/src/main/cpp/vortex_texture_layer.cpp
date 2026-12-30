// VORTEX texture layer: capa Khronos (OpenGL ES + Vulkan) que aplica estilo "Minecraft/Retro"
// solo a texturas 3D con mipmaps. El HUD 2D (sin mipmaps) no se toca.
#include <GLES3/gl32.h>
#include <GLES2/gl2ext.h>
#include <vulkan/vulkan.h>
#include <pthread.h>
#include <string.h>
#include <stdint.h>

#ifndef VORTEX_LEVEL
#define VORTEX_LEVEL 3
#endif
#ifndef VORTEX_SHARP
#define VORTEX_SHARP 1
#endif
#ifndef VORTEX_STEPPED
#define VORTEX_STEPPED 1
#endif
#ifndef VORTEX_VK_LAYER_NAME
#define VORTEX_VK_LAYER_NAME "VK_LAYER_VORTEX_l3_s1_d1"
#endif

#define EXPORT extern "C" __attribute__((visibility("default")))

#ifndef GL_TEXTURE_MAX_ANISOTROPY_EXT
#define GL_TEXTURE_MAX_ANISOTROPY_EXT 0x84FE
#endif
#define GL_TEXTURE_2D_ARRAY_ 0x8C1A
#define GL_TEXTURE_BASE_LEVEL_ 0x813C

static const int kBaseMip = (VORTEX_LEVEL == 1) ? 1 : (VORTEX_LEVEL == 2) ? 2 : (VORTEX_LEVEL == 3) ? 3 : 5;
static const GLint kMag = VORTEX_SHARP ? GL_NEAREST : GL_LINEAR;
static const GLint kMin = VORTEX_SHARP
    ? (VORTEX_STEPPED ? GL_NEAREST_MIPMAP_NEAREST : GL_NEAREST_MIPMAP_LINEAR)
    : (VORTEX_STEPPED ? GL_LINEAR_MIPMAP_NEAREST : GL_LINEAR_MIPMAP_LINEAR);

// ---------------- tablas hash fijas ----------------
static pthread_mutex_t gLock = PTHREAD_MUTEX_INITIALIZER;
static const uint32_t TOMB = 0xFFFFFFFFu;

struct Tex { uint32_t id; uint16_t w0, h0; uint8_t maxLevel, mip, hasPixels; };
struct Smp { uint32_t id; uint8_t mip; };
static Tex gTex[8192];
static Smp gSmp[1024];

template <typename T, int N>
static T* findOrCreate(T* tab, uint32_t id, bool create) {
    if (id == 0) return nullptr;
    int start = (int)(id % (uint32_t)N), firstTomb = -1;
    for (int i = 0; i < N; i++) {
        int k = (start + i) % N;
        if (tab[k].id == id) return &tab[k];
        if (tab[k].id == TOMB && firstTomb < 0) firstTomb = k;
        if (tab[k].id == 0) {
            if (!create) return nullptr;
            int s = firstTomb >= 0 ? firstTomb : k;
            memset(&tab[s], 0, sizeof(T));
            tab[s].id = id;
            return &tab[s];
        }
    }
    if (create && firstTomb >= 0) { memset(&tab[firstTomb], 0, sizeof(T)); tab[firstTomb].id = id; return &tab[firstTomb]; }
    return nullptr;
}
template <typename T, int N>
static void removeId(T* tab, uint32_t id) {
    T* t = findOrCreate<T, N>(tab, id, false);
    if (t) { memset(t, 0, sizeof(T)); t->id = TOMB; }
}

// ---------------- punteros downstream GLES ----------------
static void (*n_ActiveTexture)(GLenum);
static void (*n_BindTexture)(GLenum, GLuint);
static void (*n_DeleteTextures)(GLsizei, const GLuint*);
static void (*n_TexImage2D)(GLenum, GLint, GLint, GLsizei, GLsizei, GLint, GLenum, GLenum, const void*);
static void (*n_TexSubImage2D)(GLenum, GLint, GLint, GLint, GLsizei, GLsizei, GLenum, GLenum, const void*);
static void (*n_CompressedTexImage2D)(GLenum, GLint, GLenum, GLsizei, GLsizei, GLint, GLsizei, const void*);
static void (*n_CompressedTexSubImage2D)(GLenum, GLint, GLint, GLint, GLsizei, GLsizei, GLenum, GLsizei, const void*);
static void (*n_TexStorage2D)(GLenum, GLsizei, GLenum, GLsizei, GLsizei);
static void (*n_TexStorage3D)(GLenum, GLsizei, GLenum, GLsizei, GLsizei, GLsizei);
static void (*n_TexImage3D)(GLenum, GLint, GLint, GLsizei, GLsizei, GLsizei, GLint, GLenum, GLenum, const void*);
static void (*n_CompressedTexImage3D)(GLenum, GLint, GLenum, GLsizei, GLsizei, GLsizei, GLint, GLsizei, const void*);
static void (*n_GenerateMipmap)(GLenum);
static void (*n_TexParameteri)(GLenum, GLenum, GLint);
static void (*n_TexParameterf)(GLenum, GLenum, GLfloat);
static void (*n_TexParameteriv)(GLenum, GLenum, const GLint*);
static void (*n_TexParameterfv)(GLenum, GLenum, const GLfloat*);
static void (*n_DeleteSamplers)(GLsizei, const GLuint*);
static void (*n_SamplerParameteri)(GLuint, GLenum, GLint);
static void (*n_SamplerParameterf)(GLuint, GLenum, GLfloat);
static void (*n_SamplerParameteriv)(GLuint, GLenum, const GLint*);
static void (*n_SamplerParameterfv)(GLuint, GLenum, const GLfloat*);

static thread_local GLuint tlsUnit = 0;
static thread_local GLuint tlsBound[2][64];

static inline int tIdx(GLenum target) { return target == GL_TEXTURE_2D ? 0 : (target == GL_TEXTURE_2D_ARRAY_ ? 1 : -1); }
static inline GLuint curTex(GLenum target) { int i = tIdx(target); return (i < 0 || tlsUnit >= 64) ? 0 : tlsBound[i][tlsUnit]; }

static inline bool eligible(const Tex* t) {
    return t && t->mip && t->hasPixels && t->maxLevel >= 1 && (t->w0 == 0 || (t->w0 >= 32 && t->h0 >= 32));
}
static inline int clampedBase(const Tex* t) {
    int m = (int)t->maxLevel - 1; if (m < 1) m = 1;
    return kBaseMip < m ? kBaseMip : m;
}
// llamar con gLock tomado
static void applyTex(GLenum target, const Tex* t) {
    if (!eligible(t) || !n_TexParameteri) return;
    n_TexParameteri(target, GL_TEXTURE_BASE_LEVEL_, clampedBase(t));
    n_TexParameteri(target, GL_TEXTURE_MIN_FILTER, kMin);
    n_TexParameteri(target, GL_TEXTURE_MAG_FILTER, kMag);
}

static void noteLevel(GLenum target, int level, int w, int h, bool uploaded) {
    GLuint id = curTex(target); if (!id) return;
    pthread_mutex_lock(&gLock);
    Tex* t = findOrCreate<Tex, 8192>(gTex, id, true);
    if (t) {
        if (level == 0 && w > 0 && h > 0) { t->w0 = (uint16_t)w; t->h0 = (uint16_t)h; }
        if (level > 0) { if (level > t->maxLevel) t->maxLevel = (uint8_t)level; t->mip = 1; }
        if (uploaded && level > 0) t->hasPixels = 1;
        applyTex(target, t);
    }
    pthread_mutex_unlock(&gLock);
}
static void noteStorage(GLenum target, int levels, int w, int h) {
    GLuint id = curTex(target); if (!id) return;
    pthread_mutex_lock(&gLock);
    Tex* t = findOrCreate<Tex, 8192>(gTex, id, true);
    if (t) {
        t->w0 = (uint16_t)w; t->h0 = (uint16_t)h;
        t->hasPixels = 0; // esperar a que suban mipmaps o llamen glGenerateMipmap
        if (levels > 1) { t->maxLevel = (uint8_t)(levels - 1); t->mip = 1; }
    }
    pthread_mutex_unlock(&gLock);
}

static void h_ActiveTexture(GLenum tex) {
    tlsUnit = (tex >= GL_TEXTURE0) ? (tex - GL_TEXTURE0) : 0;
    if (n_ActiveTexture) n_ActiveTexture(tex);
}
static void h_BindTexture(GLenum target, GLuint tex) {
    int i = tIdx(target);
    if (i >= 0 && tlsUnit < 64) tlsBound[i][tlsUnit] = tex;
    if (n_BindTexture) n_BindTexture(target, tex);
}
static void h_DeleteTextures(GLsizei n, const GLuint* ids) {
    if (ids && n > 0) {
        pthread_mutex_lock(&gLock);
        for (int i = 0; i < n; i++) removeId<Tex, 8192>(gTex, ids[i]);
        pthread_mutex_unlock(&gLock);
        for (int u = 0; u < 2; u++) for (int k = 0; k < 64; k++) for (int i = 0; i < n; i++) if (tlsBound[u][k] == ids[i]) tlsBound[u][k] = 0;
    }
    if (n_DeleteTextures) n_DeleteTextures(n, ids);
}
static void h_TexImage2D(GLenum tg, GLint lv, GLint ifmt, GLsizei w, GLsizei h, GLint b, GLenum f, GLenum ty, const void* d) {
    if (n_TexImage2D) n_TexImage2D(tg, lv, ifmt, w, h, b, f, ty, d);
    if (tIdx(tg) >= 0) noteLevel(tg, lv, w, h, d != nullptr);
}
static void h_TexSubImage2D(GLenum tg, GLint lv, GLint x, GLint y, GLsizei w, GLsizei h, GLenum f, GLenum ty, const void* d) {
    if (n_TexSubImage2D) n_TexSubImage2D(tg, lv, x, y, w, h, f, ty, d);
    if (tIdx(tg) >= 0 && lv > 0) noteLevel(tg, lv, 0, 0, true);
}
static void h_CompressedTexImage2D(GLenum tg, GLint lv, GLenum ifmt, GLsizei w, GLsizei h, GLint b, GLsizei sz, const void* d) {
    if (n_CompressedTexImage2D) n_CompressedTexImage2D(tg, lv, ifmt, w, h, b, sz, d);
    if (tIdx(tg) >= 0) noteLevel(tg, lv, w, h, d != nullptr);
}
static void h_CompressedTexSubImage2D(GLenum tg, GLint lv, GLint x, GLint y, GLsizei w, GLsizei h, GLenum f, GLsizei sz, const void* d) {
    if (n_CompressedTexSubImage2D) n_CompressedTexSubImage2D(tg, lv, x, y, w, h, f, sz, d);
    if (tIdx(tg) >= 0 && lv > 0) noteLevel(tg, lv, 0, 0, true);
}
static void h_TexStorage2D(GLenum tg, GLsizei lv, GLenum ifmt, GLsizei w, GLsizei h) {
    if (n_TexStorage2D) n_TexStorage2D(tg, lv, ifmt, w, h);
    if (tIdx(tg) >= 0) noteStorage(tg, lv, w, h);
}
static void h_TexStorage3D(GLenum tg, GLsizei lv, GLenum ifmt, GLsizei w, GLsizei h, GLsizei d) {
    if (n_TexStorage3D) n_TexStorage3D(tg, lv, ifmt, w, h, d);
    if (tg == GL_TEXTURE_2D_ARRAY_) noteStorage(tg, lv, w, h);
}
static void h_TexImage3D(GLenum tg, GLint lv, GLint ifmt, GLsizei w, GLsizei h, GLsizei d, GLint b, GLenum f, GLenum ty, const void* p) {
    if (n_TexImage3D) n_TexImage3D(tg, lv, ifmt, w, h, d, b, f, ty, p);
    if (tg == GL_TEXTURE_2D_ARRAY_) noteLevel(tg, lv, w, h, p != nullptr);
}
static void h_CompressedTexImage3D(GLenum tg, GLint lv, GLenum ifmt, GLsizei w, GLsizei h, GLsizei d, GLint b, GLsizei sz, const void* p) {
    if (n_CompressedTexImage3D) n_CompressedTexImage3D(tg, lv, ifmt, w, h, d, b, sz, p);
    if (tg == GL_TEXTURE_2D_ARRAY_) noteLevel(tg, lv, w, h, p != nullptr);
}
static void h_GenerateMipmap(GLenum tg) {
    // Restaurar BASE_LEVEL=0 antes de generar mipmaps para que GLES3 parta del nivel 0 real
    if (tIdx(tg) >= 0 && n_TexParameteri) n_TexParameteri(tg, GL_TEXTURE_BASE_LEVEL_, 0);
    if (n_GenerateMipmap) n_GenerateMipmap(tg);
    if (tIdx(tg) < 0) return;
    GLuint id = curTex(tg); if (!id) return;
    pthread_mutex_lock(&gLock);
    Tex* t = findOrCreate<Tex, 8192>(gTex, id, true);
    if (t && t->w0 > 0) {
        int m = t->w0 > t->h0 ? t->w0 : t->h0, lv = 0;
        while (m > 1) { m >>= 1; lv++; }
        if (lv >= 1) { t->maxLevel = (uint8_t)lv; t->mip = 1; t->hasPixels = 1; applyTex(tg, t); }
    }
    pthread_mutex_unlock(&gLock);
}

static inline bool isMipFilter(GLint v) { return v >= 0x2700 && v <= 0x2703; }

static void texParamF(GLenum tg, GLenum pname, float v, bool isInt) {
    GLuint id = curTex(tg);
    if (id == 0 || tIdx(tg) < 0) {
        if (isInt) { if (n_TexParameteri) n_TexParameteri(tg, pname, (GLint)v); }
        else { if (n_TexParameterf) n_TexParameterf(tg, pname, v); }
        return;
    }
    pthread_mutex_lock(&gLock);
    Tex* t = findOrCreate<Tex, 8192>(gTex, id, true);
    bool followUp = false;
    if (t) {
        if (pname == GL_TEXTURE_MIN_FILTER && isMipFilter((GLint)v)) { t->mip = 1; v = (float)kMin; followUp = true; }
        else if (pname == GL_TEXTURE_MAG_FILTER && t->mip) v = (float)kMag;
        else if (pname == GL_TEXTURE_MAX_ANISOTROPY_EXT) v = 1.0f;
        else if (pname == GL_TEXTURE_BASE_LEVEL_ && eligible(t)) { int b = clampedBase(t); if ((int)v < b) v = (float)b; }
    }
    if (isInt) { if (n_TexParameteri) n_TexParameteri(tg, pname, (GLint)v); }
    else { if (n_TexParameterf) n_TexParameterf(tg, pname, v); }
    if (followUp && t && n_TexParameteri) {
        n_TexParameteri(tg, GL_TEXTURE_MAG_FILTER, kMag);
        if (eligible(t)) n_TexParameteri(tg, GL_TEXTURE_BASE_LEVEL_, clampedBase(t));
    }
    pthread_mutex_unlock(&gLock);
}
static void h_TexParameteri(GLenum tg, GLenum p, GLint v) { texParamF(tg, p, (float)v, true); }
static void h_TexParameterf(GLenum tg, GLenum p, GLfloat v) { texParamF(tg, p, v, false); }
static void h_TexParameteriv(GLenum tg, GLenum p, const GLint* v) {
    if (v && (p == GL_TEXTURE_MIN_FILTER || p == GL_TEXTURE_MAG_FILTER || p == GL_TEXTURE_BASE_LEVEL_)) texParamF(tg, p, (float)v[0], true);
    else if (n_TexParameteriv) n_TexParameteriv(tg, p, v);
}
static void h_TexParameterfv(GLenum tg, GLenum p, const GLfloat* v) {
    if (v && (p == GL_TEXTURE_MIN_FILTER || p == GL_TEXTURE_MAG_FILTER || p == GL_TEXTURE_BASE_LEVEL_ || p == GL_TEXTURE_MAX_ANISOTROPY_EXT)) texParamF(tg, p, v[0], false);
    else if (n_TexParameterfv) n_TexParameterfv(tg, p, v);
}

// ---- samplers (Unity usa objetos Sampler en GLES3) ----
static void smpParam(GLuint s, GLenum pname, float v, bool isInt) {
    pthread_mutex_lock(&gLock);
    Smp* sm = findOrCreate<Smp, 1024>(gSmp, s, true);
    bool followUp = false;
    if (sm) {
        if (pname == GL_TEXTURE_MIN_FILTER && isMipFilter((GLint)v)) { sm->mip = 1; v = (float)kMin; followUp = true; }
        else if (pname == GL_TEXTURE_MAG_FILTER && sm->mip) v = (float)kMag;
        else if (pname == GL_TEXTURE_MAX_ANISOTROPY_EXT) v = 1.0f;
    }
    if (isInt) { if (n_SamplerParameteri) n_SamplerParameteri(s, pname, (GLint)v); }
    else { if (n_SamplerParameterf) n_SamplerParameterf(s, pname, v); }
    if (followUp && n_SamplerParameteri) n_SamplerParameteri(s, GL_TEXTURE_MAG_FILTER, kMag);
    pthread_mutex_unlock(&gLock);
}
static void h_SamplerParameteri(GLuint s, GLenum p, GLint v) { smpParam(s, p, (float)v, true); }
static void h_SamplerParameterf(GLuint s, GLenum p, GLfloat v) { smpParam(s, p, v, false); }
static void h_SamplerParameteriv(GLuint s, GLenum p, const GLint* v) {
    if (v && (p == GL_TEXTURE_MIN_FILTER || p == GL_TEXTURE_MAG_FILTER)) smpParam(s, p, (float)v[0], true);
    else if (n_SamplerParameteriv) n_SamplerParameteriv(s, p, v);
}
static void h_SamplerParameterfv(GLuint s, GLenum p, const GLfloat* v) {
    if (v && (p == GL_TEXTURE_MIN_FILTER || p == GL_TEXTURE_MAG_FILTER || p == GL_TEXTURE_MAX_ANISOTROPY_EXT)) smpParam(s, p, v[0], false);
    else if (n_SamplerParameterfv) n_SamplerParameterfv(s, p, v);
}
static void h_DeleteSamplers(GLsizei n, const GLuint* ids) {
    if (ids && n > 0) {
        pthread_mutex_lock(&gLock);
        for (int i = 0; i < n; i++) removeId<Smp, 1024>(gSmp, ids[i]);
        pthread_mutex_unlock(&gLock);
    }
    if (n_DeleteSamplers) n_DeleteSamplers(n, ids);
}

typedef void* (*PFN_getNext)(void*, const char*);
EXPORT void AndroidGLESLayer_Initialize(void* layer_id, PFN_getNext get_next) { (void)layer_id; (void)get_next; }

#define HOOK(NAME) if (!strcmp(name, "gl" #NAME)) { n_##NAME = (decltype(n_##NAME))next; return next ? (void*)h_##NAME : nullptr; }

EXPORT void* AndroidGLESLayer_GetProcAddress(const char* name, void* next) {
    if (!next || !name) return next;
    HOOK(ActiveTexture) HOOK(BindTexture) HOOK(DeleteTextures)
    HOOK(TexImage2D) HOOK(TexSubImage2D) HOOK(CompressedTexImage2D) HOOK(CompressedTexSubImage2D)
    HOOK(TexStorage2D) HOOK(TexStorage3D)
    HOOK(TexImage3D) HOOK(CompressedTexImage3D) HOOK(GenerateMipmap)
    HOOK(TexParameteri) HOOK(TexParameterf) HOOK(TexParameteriv) HOOK(TexParameterfv)
    HOOK(SamplerParameteri) HOOK(SamplerParameterf) HOOK(SamplerParameteriv) HOOK(SamplerParameterfv)
    HOOK(DeleteSamplers)
    return next;
}

// ======================= Vulkan =======================
struct VkLayerInstanceLink_ { VkLayerInstanceLink_* pNext; PFN_vkGetInstanceProcAddr pfnNextGetInstanceProcAddr; void* pfnNextGetPhysicalDeviceProcAddr; };
struct VkLayerInstanceCreateInfo_ { VkStructureType sType; const void* pNext; int function; VkLayerInstanceLink_* pLayerInfo; };
struct VkLayerDeviceLink_ { VkLayerDeviceLink_* pNext; PFN_vkGetInstanceProcAddr pfnNextGetInstanceProcAddr; PFN_vkGetDeviceProcAddr pfnNextGetDeviceProcAddr; };
struct VkLayerDeviceCreateInfo_ { VkStructureType sType; const void* pNext; int function; VkLayerDeviceLink_* pLayerInfo; };
struct NegotiateIface { VkStructureType sType; void* pNext; uint32_t loaderLayerInterfaceVersion; PFN_vkGetInstanceProcAddr pfnGetInstanceProcAddr; PFN_vkGetDeviceProcAddr pfnGetDeviceProcAddr; void* pfnGetPhysicalDeviceProcAddr; };

static pthread_mutex_t gVkLock = PTHREAD_MUTEX_INITIALIZER;
static VkInstance gLastInstance = VK_NULL_HANDLE;
static PFN_vkGetInstanceProcAddr gNextGIPA = nullptr;
static PFN_vkGetDeviceProcAddr gNextGDPA = nullptr;
static PFN_vkCreateSampler gNextCreateSampler = nullptr;
static PFN_vkDestroyInstance gNextDestroyInstance = nullptr;
static PFN_vkDestroyDevice gNextDestroyDevice = nullptr;

extern "C" VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL vortexGIPA(VkInstance, const char*) __asm__(VORTEX_VK_LAYER_NAME "GetInstanceProcAddr");
extern "C" VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL vortexGDPA(VkDevice, const char*) __asm__(VORTEX_VK_LAYER_NAME "GetDeviceProcAddr");

static VKAPI_ATTR VkResult VKAPI_CALL vx_CreateInstance(const VkInstanceCreateInfo* ci, const VkAllocationCallbacks* a, VkInstance* out) {
    if (!ci || !out) return VK_ERROR_INITIALIZATION_FAILED;
    VkLayerInstanceCreateInfo_* l = (VkLayerInstanceCreateInfo_*)ci->pNext;
    while (l && !(l->sType == 47 && l->function == 0)) l = (VkLayerInstanceCreateInfo_*)l->pNext;
    if (!l || !l->pLayerInfo || !l->pLayerInfo->pfnNextGetInstanceProcAddr) return VK_ERROR_INITIALIZATION_FAILED;
    PFN_vkGetInstanceProcAddr nextGipa = l->pLayerInfo->pfnNextGetInstanceProcAddr;
    l->pLayerInfo = l->pLayerInfo->pNext;
    PFN_vkCreateInstance fn = (PFN_vkCreateInstance)nextGipa(VK_NULL_HANDLE, "vkCreateInstance");
    if (!fn) return VK_ERROR_INITIALIZATION_FAILED;
    VkResult r = fn(ci, a, out);
    if (r == VK_SUCCESS) {
        pthread_mutex_lock(&gVkLock);
        gLastInstance = *out;
        gNextGIPA = nextGipa;
        gNextDestroyInstance = (PFN_vkDestroyInstance)nextGipa(*out, "vkDestroyInstance");
        pthread_mutex_unlock(&gVkLock);
    }
    return r;
}
static VKAPI_ATTR void VKAPI_CALL vx_DestroyInstance(VkInstance i, const VkAllocationCallbacks* a) {
    pthread_mutex_lock(&gVkLock);
    PFN_vkDestroyInstance fn = gNextDestroyInstance;
    if (gLastInstance == i) gLastInstance = VK_NULL_HANDLE;
    pthread_mutex_unlock(&gVkLock);
    if (fn) fn(i, a);
}

static VKAPI_ATTR VkResult VKAPI_CALL vx_CreateDevice(VkPhysicalDevice pd, const VkDeviceCreateInfo* ci, const VkAllocationCallbacks* a, VkDevice* out) {
    if (!ci || !out) return VK_ERROR_INITIALIZATION_FAILED;
    VkLayerDeviceCreateInfo_* l = (VkLayerDeviceCreateInfo_*)ci->pNext;
    while (l && !(l->sType == 48 && l->function == 0)) l = (VkLayerDeviceCreateInfo_*)l->pNext;
    if (!l || !l->pLayerInfo || !l->pLayerInfo->pfnNextGetInstanceProcAddr || !l->pLayerInfo->pfnNextGetDeviceProcAddr) return VK_ERROR_INITIALIZATION_FAILED;
    PFN_vkGetInstanceProcAddr gipa = l->pLayerInfo->pfnNextGetInstanceProcAddr;
    PFN_vkGetDeviceProcAddr gdpa = l->pLayerInfo->pfnNextGetDeviceProcAddr;
    l->pLayerInfo = l->pLayerInfo->pNext;
    pthread_mutex_lock(&gVkLock);
    VkInstance inst = gLastInstance;
    pthread_mutex_unlock(&gVkLock);
    PFN_vkCreateDevice fn = (PFN_vkCreateDevice)gipa(inst, "vkCreateDevice");
    if (!fn) fn = (PFN_vkCreateDevice)gipa(VK_NULL_HANDLE, "vkCreateDevice");
    if (!fn) return VK_ERROR_INITIALIZATION_FAILED;
    VkResult r = fn(pd, ci, a, out);
    if (r == VK_SUCCESS) {
        pthread_mutex_lock(&gVkLock);
        gNextGDPA = gdpa;
        gNextCreateSampler = (PFN_vkCreateSampler)gdpa(*out, "vkCreateSampler");
        gNextDestroyDevice = (PFN_vkDestroyDevice)gdpa(*out, "vkDestroyDevice");
        pthread_mutex_unlock(&gVkLock);
    }
    return r;
}
static VKAPI_ATTR void VKAPI_CALL vx_DestroyDevice(VkDevice d, const VkAllocationCallbacks* a) {
    pthread_mutex_lock(&gVkLock);
    PFN_vkDestroyDevice fn = gNextDestroyDevice;
    pthread_mutex_unlock(&gVkLock);
    if (fn) fn(d, a);
}

static VKAPI_ATTR VkResult VKAPI_CALL vx_CreateSampler(VkDevice d, const VkSamplerCreateInfo* ci, const VkAllocationCallbacks* a, VkSampler* out) {
    pthread_mutex_lock(&gVkLock);
    PFN_vkCreateSampler fn = gNextCreateSampler;
    pthread_mutex_unlock(&gVkLock);
    if (!fn) return VK_ERROR_INITIALIZATION_FAILED;
    if (ci && ci->maxLod > 0.5f && !ci->compareEnable && !ci->unnormalizedCoordinates) {
        VkSamplerCreateInfo c = *ci;
        c.anisotropyEnable = VK_FALSE;
        c.maxAnisotropy = 1.0f;
        c.magFilter = VORTEX_SHARP ? VK_FILTER_NEAREST : VK_FILTER_LINEAR;
        c.minFilter = VORTEX_SHARP ? VK_FILTER_NEAREST : VK_FILTER_LINEAR;
        c.mipmapMode = VORTEX_STEPPED ? VK_SAMPLER_MIPMAP_MODE_NEAREST : VK_SAMPLER_MIPMAP_MODE_LINEAR;
        // Respetar maxSamplerLodBias garantizado (2.0) y usar minLod para niveles altos (3..5)
        float target = (float)kBaseMip;
        float safeBias = target > 2.0f ? 2.0f : target;
        c.mipLodBias = ci->mipLodBias + safeBias;
        if (c.mipLodBias > 2.0f) c.mipLodBias = 2.0f;
        float maxSafeMin = (c.maxLod < 64.0f) ? (c.maxLod > 1.0f ? c.maxLod - 1.0f : 0.0f) : target;
        float wantedMin = target < maxSafeMin ? target : maxSafeMin;
        if (c.minLod < wantedMin) c.minLod = wantedMin;
        return fn(d, &c, a, out);
    }
    return fn(d, ci, a, out);
}

static VKAPI_ATTR VkResult VKAPI_CALL vx_EnumInstLayers(uint32_t* n, VkLayerProperties* p) {
    if (!n) return VK_ERROR_INITIALIZATION_FAILED;
    if (!p) { *n = 1; return VK_SUCCESS; }
    if (*n < 1) return VK_INCOMPLETE;
    memset(p, 0, sizeof(VkLayerProperties));
    strncpy(p->layerName, VORTEX_VK_LAYER_NAME, VK_MAX_EXTENSION_NAME_SIZE - 1);
    strncpy(p->description, "VORTEX texture style layer", VK_MAX_DESCRIPTION_SIZE - 1);
    p->specVersion = VK_API_VERSION_1_1; p->implementationVersion = 1;
    *n = 1; return VK_SUCCESS;
}
EXPORT VKAPI_ATTR VkResult VKAPI_CALL vkEnumerateInstanceLayerProperties(uint32_t* n, VkLayerProperties* p) { return vx_EnumInstLayers(n, p); }
EXPORT VKAPI_ATTR VkResult VKAPI_CALL vkEnumerateDeviceLayerProperties(VkPhysicalDevice, uint32_t* n, VkLayerProperties* p) { return vx_EnumInstLayers(n, p); }
EXPORT VKAPI_ATTR VkResult VKAPI_CALL vkEnumerateInstanceExtensionProperties(const char* ln, uint32_t* n, VkExtensionProperties*) {
    if (ln && !strcmp(ln, VORTEX_VK_LAYER_NAME)) { if (n) *n = 0; return VK_SUCCESS; }
    return VK_ERROR_LAYER_NOT_PRESENT;
}
EXPORT VKAPI_ATTR VkResult VKAPI_CALL vkEnumerateDeviceExtensionProperties(VkPhysicalDevice, const char* ln, uint32_t* n, VkExtensionProperties*) {
    if (ln && !strcmp(ln, VORTEX_VK_LAYER_NAME)) { if (n) *n = 0; return VK_SUCCESS; }
    return VK_ERROR_LAYER_NOT_PRESENT;
}

extern "C" VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL vortexGDPA(VkDevice d, const char* name) {
    if (!name) return nullptr;
    if (!strcmp(name, "vkGetDeviceProcAddr")) return (PFN_vkVoidFunction)vortexGDPA;
    if (!strcmp(name, "vkCreateSampler")) return (PFN_vkVoidFunction)vx_CreateSampler;
    if (!strcmp(name, "vkDestroyDevice")) return (PFN_vkVoidFunction)vx_DestroyDevice;
    return gNextGDPA ? gNextGDPA(d, name) : nullptr;
}
extern "C" VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL vortexGIPA(VkInstance i, const char* name) {
    if (!name) return nullptr;
    if (!strcmp(name, "vkGetInstanceProcAddr")) return (PFN_vkVoidFunction)vortexGIPA;
    if (!strcmp(name, "vkGetDeviceProcAddr")) return (PFN_vkVoidFunction)vortexGDPA;
    if (!strcmp(name, "vkCreateInstance")) return (PFN_vkVoidFunction)vx_CreateInstance;
    if (!strcmp(name, "vkDestroyInstance")) return (PFN_vkVoidFunction)vx_DestroyInstance;
    if (!strcmp(name, "vkCreateDevice")) return (PFN_vkVoidFunction)vx_CreateDevice;
    if (!strcmp(name, "vkEnumerateInstanceLayerProperties")) return (PFN_vkVoidFunction)vkEnumerateInstanceLayerProperties;
    if (!strcmp(name, "vkEnumerateDeviceLayerProperties")) return (PFN_vkVoidFunction)vkEnumerateDeviceLayerProperties;
    if (!strcmp(name, "vkEnumerateInstanceExtensionProperties")) return (PFN_vkVoidFunction)vkEnumerateInstanceExtensionProperties;
    if (!strcmp(name, "vkEnumerateDeviceExtensionProperties")) return (PFN_vkVoidFunction)vkEnumerateDeviceExtensionProperties;
    return gNextGIPA ? gNextGIPA(i, name) : nullptr;
}
EXPORT VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL vkGetInstanceProcAddr(VkInstance i, const char* n) { return vortexGIPA(i, n); }
EXPORT VKAPI_ATTR PFN_vkVoidFunction VKAPI_CALL vkGetDeviceProcAddr(VkDevice d, const char* n) { return vortexGDPA(d, n); }
EXPORT VKAPI_ATTR VkResult VKAPI_CALL vkNegotiateLoaderLayerInterfaceVersion(NegotiateIface* s) {
    if (!s) return VK_ERROR_INITIALIZATION_FAILED;
    if (s->loaderLayerInterfaceVersion > 2) s->loaderLayerInterfaceVersion = 2;
    s->pfnGetInstanceProcAddr = vortexGIPA;
    s->pfnGetDeviceProcAddr = vortexGDPA;
    s->pfnGetPhysicalDeviceProcAddr = nullptr;
    return VK_SUCCESS;
}
