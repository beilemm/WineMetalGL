// WineMetalGL iOS bridge.
//
// libwinemetalgl.dylib exports only the wmgl_* driver ABI. This library sits in
// front of it for LWJGL: it exports every OpenGL entry point, creates the
// WineMetalGL context on the first GL call (on the calling, i.e. render,
// thread) and presents frames when Java calls Native.swap().
#import <Foundation/Foundation.h>
#import <QuartzCore/QuartzCore.h>
#import <UIKit/UIKit.h>
#include <jni.h>
#include <atomic>
#include <math.h>
#include <stdlib.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdio.h>
#include <time.h>
#include <unistd.h>
#include <winemetalgl/driver.h>
#include "gl_names.gen.h"

#define BRIDGE_EXPORT extern "C" __attribute__((visibility("default")))

extern "C" {
// Filled lazily by bridge_resolve; read by the generated stubs.
__attribute__((visibility("hidden"))) void *bridge_slots[WMGL_BRIDGE_GL_COUNT];
}

static pthread_mutex_t g_lock = PTHREAD_MUTEX_INITIALIZER;
static bool g_tried = false;
static wmgl_context *g_ctx = nullptr;
static wmgl_surface *g_surface = nullptr;
static CAMetalLayer *g_layer = nil;
static int g_width = 0, g_height = 0;
static int g_unsupported_logged = 0;
static unsigned g_swap_count = 0;
static unsigned long long g_last_swap_ns = 0;

static void start_watchdog(void);

static void blog(const char *fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    fputs("[winemetalgl-bridge] ", stderr);
    vfprintf(stderr, fmt, ap);
    fputc('\n', stderr);
    fflush(stderr);
    va_end(ap);
}

// Proves in latestlog.txt that the dylib was loaded and that its stderr reaches the log.
__attribute__((constructor)) static void bridge_loaded_marker(void) {
    blog("bridge dylib loaded");
}

static bool usable_layer(CALayer *layer) {
    return !layer.hidden && layer.opacity > 0.01f && layer.bounds.size.width >= 1 &&
           layer.bounds.size.height >= 1;
}

// Visits every visible CAMetalLayer and keeps the largest (ties: the first found).
static void find_layer_in(CALayer *layer, CAMetalLayer *__strong *best, CGFloat *best_area) {
    if (!usable_layer(layer)) return;
    if ([layer isKindOfClass:[CAMetalLayer class]]) {
        CGFloat area = layer.bounds.size.width * layer.bounds.size.height;
        if (area > *best_area) {
            *best_area = area;
            *best = (CAMetalLayer *)layer;
        }
    }
    for (CALayer *sub in layer.sublayers) find_layer_in(sub, best, best_area);
}

// The layer to attach to. Nothing on it is changed here.
static CAMetalLayer *find_metal_layer(void) {
    __block CAMetalLayer *best = nil;
    void (^work)(void) = ^{
        CAMetalLayer *found = nil;
        CGFloat area = 0;
        for (UIScene *scene in [UIApplication sharedApplication].connectedScenes) {
            if (![scene isKindOfClass:[UIWindowScene class]]) continue;
            for (UIWindow *window in ((UIWindowScene *)scene).windows) {
                if (window.hidden) continue;
                find_layer_in(window.layer, &found, &area);
            }
        }
        best = found;
    };
    if ([NSThread isMainThread]) work();
    else dispatch_sync(dispatch_get_main_queue(), work);
    return best;
}

static CALayer *g_host = nil; // the launcher's layer that ours is attached to

static void on_main(void (^work)(void)) {
    if ([NSThread isMainThread]) work();
    else dispatch_sync(dispatch_get_main_queue(), work);
}

// A private CAMetalLayer inside the launcher's one, so the two renderers never share
// drawables. Index 0 keeps it below any subviews of the host (on-screen controls).
// WINEMETALGL_IOS_OWN_LAYER=0 draws into the launcher's layer as before.
// Launchers on non-Metal renderers (OSMesa/Zink) have no CAMetalLayer at all. Then the
// host is the game's surface view (a class named *SurfaceView), else the key window's root view.
static UIView *find_surface_view(UIView *view) {
    if (view.hidden || view.bounds.size.width < 1 || view.bounds.size.height < 1) return nil;
    if ([NSStringFromClass([view class]) hasSuffix:@"SurfaceView"]) return view;
    for (UIView *sub in view.subviews) {
        UIView *found = find_surface_view(sub);
        if (found) return found;
    }
    return nil;
}

static CALayer *find_fallback_host(void) {
    __block CALayer *host = nil;
    on_main(^{
        UIView *root = nil;
        for (UIScene *scene in [UIApplication sharedApplication].connectedScenes) {
            if (![scene isKindOfClass:[UIWindowScene class]]) continue;
            for (UIWindow *window in ((UIWindowScene *)scene).windows) {
                if (window.hidden) continue;
                UIView *found = find_surface_view(window);
                if (found) {
                    host = found.layer;
                    return;
                }
                if (window.isKeyWindow) root = window.rootViewController.view;
            }
        }
        host = root.layer;
    });
    return host;
}

static CAMetalLayer *attach_own_layer(CALayer *host) {
    const char *v = getenv("WINEMETALGL_IOS_OWN_LAYER");
    if (!host) return nil;
    BOOL metal = [host isKindOfClass:[CAMetalLayer class]];
    if (metal && v && v[0] == '0') {
        on_main(^{ host.contentsGravity = kCAGravityResize; });
        return (CAMetalLayer *)host;
    }
    __block CAMetalLayer *own = nil;
    on_main(^{
        [CATransaction begin];
        [CATransaction setDisableActions:YES];
        own = [CAMetalLayer layer];
        own.name = @"winemetalgl";
        own.frame = host.bounds;
        own.contentsScale = metal ? host.contentsScale : UIScreen.mainScreen.nativeScale;
        own.contentsGravity = kCAGravityResize;
        own.opaque = YES;
        CGSize size = metal ? ((CAMetalLayer *)host).drawableSize : CGSizeZero;
        if (size.width >= 1 && size.height >= 1) own.drawableSize = size;
        // A plain view draws the launcher's picture in its own layer: ours goes over its
        // sublayers. In a Metal host, index 0 keeps subviews (controls) above ours.
        if (metal) [host insertSublayer:own atIndex:0];
        else [host addSublayer:own];
        [CATransaction commit];
    });
    g_host = host;
    blog("own layer attached to %s", NSStringFromClass([host class]).UTF8String);
    return own;
}

static void layer_pixel_size(CAMetalLayer *layer, int *w, int *h) {
    CGSize s = layer.drawableSize;
    if (s.width < 1 || s.height < 1) {
        CGFloat scale = layer.contentsScale > 0 ? layer.contentsScale : 1;
        s = CGSizeMake(layer.bounds.size.width * scale, layer.bounds.size.height * scale);
    }
    *w = (int)s.width;
    *h = (int)s.height;
}

static int g_fit_logged = 0;

// Minecraft sizes its viewport and GUI scale from its own framebuffer size. If the
// CAMetalLayer drawable differs from it (for example after the launcher lowers the
// render resolution), the game draws a bigger picture than the surface and the right
// and bottom parts are cropped. Make the drawable exactly the game's framebuffer size;
// the layer (contentsGravity = resize) then scales it to fill the screen.
static void fit_layer_to_game(int w, int h) {
    CGSize cur = g_layer.drawableSize;
    // 1 px jitter (1584x730 <-> 1585x731) is not worth a drawable reallocation.
    if (abs((int)cur.width - w) <= 1 && abs((int)cur.height - h) <= 1) return;
    if (w > 16384 || h > 16384) return;
    if (g_fit_logged++ < 8)
        blog("game framebuffer %dx%d, layer drawable %dx%d: resizing the drawable", w, h,
             (int)cur.width, (int)cur.height);
    g_layer.drawableSize = CGSizeMake(w, h);
}

// Automatic MetalFX (on unless WINEMETALGL_IOS_UPSCALE=0): whatever resolution the
// launcher gives the game, the frame is upscaled to the screen's native pixels.
static bool upscale_enabled(void) {
    const char *v = getenv("WINEMETALGL_IOS_UPSCALE");
    return !v || v[0] != '0';
}

static std::atomic<int> g_out_width{0}, g_out_height{0};

// The layer's size in native screen pixels (the launcher may lower contentsScale).
static void update_output_size(CAMetalLayer *layer) {
    void (^work)(void) = ^{
        CGFloat scale = UIScreen.mainScreen.nativeScale;
        g_out_width = (int)lround(layer.bounds.size.width * scale);
        g_out_height = (int)lround(layer.bounds.size.height * scale);
    };
    if ([NSThread isMainThread]) work();
    else dispatch_sync(dispatch_get_main_queue(), work);
}

// Follows rotation and scale changes without blocking the render thread.
static void refresh_layers_async(void) {
    CALayer *host = g_host;
    CAMetalLayer *own = g_layer;
    dispatch_async(dispatch_get_main_queue(), ^{
        if (host && own != host &&
            (!CGRectEqualToRect(own.frame, host.bounds) ||
             ([host isKindOfClass:[CAMetalLayer class]] && own.contentsScale != host.contentsScale))) {
            [CATransaction begin];
            [CATransaction setDisableActions:YES];
            own.frame = host.bounds;
            if ([host isKindOfClass:[CAMetalLayer class]]) own.contentsScale = host.contentsScale;
            [CATransaction commit];
        }
        CGFloat scale = UIScreen.mainScreen.nativeScale;
        g_out_width = (int)lround(own.bounds.size.width * scale);
        g_out_height = (int)lround(own.bounds.size.height * scale);
    });
}

// Apple's Metal performance HUD (FPS, GPU time, memory) on the game's layer.
static void apply_hud(CAMetalLayer *layer) {
    const char *v = getenv("WINEMETALGL_IOS_HUD");
    if (!layer || !v || v[0] != '1') return;
    void (^work)(void) = ^{ layer.developerHUDProperties = @{@"mode": @"default"}; };
    if ([NSThread isMainThread]) work();
    else dispatch_sync(dispatch_get_main_queue(), work);
    blog("Metal performance HUD requested");
}

static int choose_pixel_format(void) {
    wmgl_pixel_format formats[256];
    unsigned onscreen = 0;
    unsigned total = wmgl_get_pixel_formats(formats, 256, &onscreen);
    if (total > 256) total = 256;
    int best = 1, best_score = -1;
    for (unsigned i = 0; i < total; i++) {
        const wmgl_pixel_format &f = formats[i];
        if (!f.draw_to_window || !f.double_buffer) continue;
        int score = 0;
        if (f.red_bits == 8 && f.green_bits == 8 && f.blue_bits == 8) score += 8;
        if (f.alpha_bits == 8) score += 2;
        if (f.depth_bits == 24) score += 4;
        if (f.stencil_bits == 8) score += 4;
        if (f.samples == 0 && f.sample_buffers == 0) score += 4;
        if (!f.srgb_capable) score += 2;
        if (!f.float_components) score += 4;
        if (!f.stereo) score += 2;
        if (!f.accum_bits) score += 1;
        if (score > best_score) {
            best_score = score;
            best = (int)i + 1;
        }
    }
    blog("pixel format %d of %u (score %d)", best, total, best_score);
    return best;
}

static void create_context_locked(void) {
    wmgl_log_set_host("Minecraft", "iOS bridge");
    int rc = wmgl_initialize(WMGL_DRIVER_ABI_VERSION);
    if (rc != 0) {
        blog("wmgl_initialize failed: %d", rc);
        return;
    }
    // A fixed factor would multiply the automatic output size.
    unsetenv("WINEMETALGL_METALFX");
    int format = choose_pixel_format();

    CALayer *host = find_metal_layer();
    if (!host) host = find_fallback_host();
    g_layer = attach_own_layer(host);
    if (g_layer) {
        layer_pixel_size(g_layer, &g_width, &g_height);
        blog("found CAMetalLayer %dx%d", g_width, g_height);
        apply_hud(g_layer);
        g_surface = wmgl_surface_create_window((__bridge void *)g_layer, format, g_width, g_height);
    } else {
        blog("no CAMetalLayer found, using an offscreen surface (nothing will be shown)");
        g_surface = wmgl_surface_create_pbuffer(format, 1280, 720);
    }
    if (!g_surface) {
        blog("surface creation failed");
        return;
    }

    int core_major = 3, core_minor = 3, compat_major = 0, compat_minor = 0;
    wmgl_max_versions(&core_major, &core_minor, &compat_major, &compat_minor);
    blog("core profile up to %d.%d", core_major, core_minor);

    // WGL_CONTEXT_MAJOR/MINOR_VERSION_ARB, PROFILE_MASK (core), FLAGS (forward compatible).
    int full[] = {0x2091, core_major, 0x2092, core_minor, 0x9126, 0x1, 0x2094, 0x2, 0};
    int no_flags[] = {0x2091, core_major, 0x2092, core_minor, 0x9126, 0x1, 0};
    int error = 0;
    g_ctx = wmgl_context_create(format, nullptr, full, &error);
    if (!g_ctx) {
        blog("context create (forward compatible) failed: %d", error);
        g_ctx = wmgl_context_create(format, nullptr, no_flags, &error);
    }
    if (!g_ctx) {
        blog("context create (core) failed: %d", error);
        g_ctx = wmgl_context_create(format, nullptr, nullptr, &error);
    }
    if (!g_ctx) {
        blog("context create failed: %d", error);
        return;
    }
    int ok = wmgl_make_current(g_ctx, g_surface, g_surface);
    blog("make current: %d, renderer: %s", ok, wmgl_renderer_string());
    start_watchdog();
}

// Logs once, 15 s after the context exists, whether any frame was presented.
static void *watchdog_main(void *) {
    sleep(15);
    blog("watchdog: %u frames presented so far", g_swap_count);
    return nullptr;
}

static void start_watchdog(void) {
    pthread_t thread;
    if (pthread_create(&thread, nullptr, watchdog_main, nullptr) == 0) pthread_detach(thread);
}

static void ensure_context(void) {
    pthread_mutex_lock(&g_lock);
    if (!g_tried) {
        g_tried = true;
        @autoreleasepool {
            create_context_locked();
        }
    }
    pthread_mutex_unlock(&g_lock);
}

static long bridge_unsupported(void) { return 0; }

static bool g_first_call_logged = false;

extern "C" __attribute__((visibility("hidden"))) void *bridge_resolve(unsigned index) {
    if (!g_first_call_logged) {
        g_first_call_logged = true;
        blog("first GL call: %s", index < WMGL_BRIDGE_GL_COUNT ? bridge_gl_names[index] : "?");
    }
    ensure_context();
    void *fn = index < WMGL_BRIDGE_GL_COUNT ? wmgl_get_proc_address(bridge_gl_names[index]) : nullptr;
    if (!fn) {
        if (g_unsupported_logged++ < 20)
            blog("unsupported GL function: %s", index < WMGL_BRIDGE_GL_COUNT ? bridge_gl_names[index] : "?");
        fn = (void *)&bridge_unsupported;
    }
    if (index < WMGL_BRIDGE_GL_COUNT) __atomic_store_n(&bridge_slots[index], fn, __ATOMIC_RELEASE);
    return fn;
}

// Called from the Java hooks, on the render thread. fb_width/fb_height are the game's
// framebuffer size in pixels (0 when unknown). Several hooks may fire in one frame, so
// calls closer than 2 ms to the previous one are ignored.
BRIDGE_EXPORT void Java_winemetalgl_ios_Native_swap(void *env, void *cls, int fb_width, int fb_height) {
    if (!g_surface) return;
    unsigned long long now = clock_gettime_nsec_np(CLOCK_UPTIME_RAW);
    if (g_last_swap_ns && now - g_last_swap_ns < 2000000ull) return;
    g_last_swap_ns = now;
    @autoreleasepool {
        if (g_layer) {
            if ((g_swap_count & 31) == 0) refresh_layers_async();
            bool known = fb_width > 0 && fb_height > 0;
            bool upscale = known && upscale_enabled();
            if (upscale) {
                // Refreshed now and then, to follow rotation and window changes.
                if (g_out_width <= 0) update_output_size(g_layer);
                upscale = g_out_width >= fb_width && g_out_height >= fb_height;
            }
            if (known)
                fit_layer_to_game(upscale ? g_out_width.load() : fb_width, upscale ? g_out_height.load() : fb_height);
            wmgl_surface_set_output(g_surface, upscale ? g_out_width.load() : 0, upscale ? g_out_height.load() : 0);
            if (known || (g_swap_count & 31) == 0) {
                int w = fb_width, h = fb_height;
                if (!known) layer_pixel_size(g_layer, &w, &h);
                if (w > 0 && h > 0 && (w != g_width || h != g_height)) {
                    g_width = w;
                    g_height = h;
                    blog("window resized to %dx%d", w, h);
                    wmgl_surface_flush(g_surface, WMGL_FLUSH_UPDATED, w, h, 0);
                }
            }
        }
        int presented = wmgl_surface_swap(g_surface);
        if (g_swap_count++ == 0) blog("first swap, presented=%d", presented);
    }
}

// Applies config/winemetalgl.conf. Must run before the context is created.
BRIDGE_EXPORT void Java_winemetalgl_ios_Native_applyConfig(JNIEnv *env, jclass cls, jstring text) {
    if (!text) return;
    const char *chars = env->GetStringUTFChars(text, nullptr);
    if (!chars) return;
    wmgl_apply_game_settings(chars);
    env->ReleaseStringUTFChars(text, chars);
}

// Creates the context eagerly, on the calling (render) thread. Idempotent.
BRIDGE_EXPORT int Java_winemetalgl_ios_Native_ensureContext(void *env, void *cls) {
    ensure_context();
    return g_ctx != nullptr ? 1 : 0;
}
