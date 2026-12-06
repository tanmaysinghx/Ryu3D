package org.zeronura.nulzs.core;

import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.macosx.ObjCRuntime;
import org.zeronura.nulzs.Window;
import org.zeronura.nulzs.render.Texture;

import java.io.IOException;
import java.nio.ByteBuffer;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.stb.STBImage.*;
import static org.lwjgl.system.JNI.*;
import static org.lwjgl.system.MemoryUtil.*;
import static org.lwjgl.system.macosx.ObjCRuntime.objc_getClass;
import static org.lwjgl.system.macosx.ObjCRuntime.sel_registerName;

/** Packaged dragon artwork. Each caller owns the returned texture for its GL context. */
public final class Branding {
    private static final String BADGE = "/branding/nulzs-icon.png";

    private Branding() { }

    public static Texture loadMark() {
        return load("/branding/nulzs-outline.png");
    }

    public static Texture loadBadge() {
        return load(BADGE);
    }

    /** Optional per-release splash background; returns null when absent so the dark reveal acts as fallback. */
    public static Texture loadSplashBackground() {
        for (String candidate : new String[]{"/branding/splash-background.png", "/branding/splash-background.jpg"}) {
            if (Branding.class.getResource(candidate) != null) {
                return load(candidate);
            }
        }
        return null;
    }

    private static Texture load(String resource) {
        try {
            ByteBuffer png = readPng(resource);
            try {
                return Texture.fromMemory(png);
            } finally {
                memFree(png);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[Ryu3D] Brand artwork: " + e.getMessage());
            return null;
        }
    }

    /** Returns encoded image data in native memory. The caller releases it with memFree. */
    private static ByteBuffer readPng(String resource) throws IOException {
        try (var stream = Branding.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IOException("Missing " + resource);
            }
            byte[] bytes = stream.readAllBytes();
            return memAlloc(bytes.length).put(bytes).flip();
        }
    }

    static void installApplicationIcon(Window window) {
        int platform = glfwGetPlatform();
        if (platform != GLFW_PLATFORM_COCOA && platform != GLFW_PLATFORM_WIN32 && platform != GLFW_PLATFORM_X11) {
            return;
        }
        try {
            ByteBuffer png = readPng(BADGE);
            try {
                if (platform == GLFW_PLATFORM_COCOA) {
                    setDockIcon(png);
                } else {
                    setWindowIcon(window, png);
                }
            } finally {
                memFree(png);
            }
        } catch (IOException e) {
            System.err.println("[Ryu3D] Application icon: " + e.getMessage());
        }
    }

    private static void setWindowIcon(Window window, ByteBuffer png) throws IOException {
        try (var stack = MemoryStack.stackPush()) {
            var width = stack.mallocInt(1);
            var height = stack.mallocInt(1);
            ByteBuffer pixels = stbi_load_from_memory(png, width, height, stack.mallocInt(1), 4);
            if (pixels == null) {
                throw new IOException("Cannot decode " + BADGE + ": " + stbi_failure_reason());
            }
            try {
                var images = GLFWImage.malloc(1, stack);
                images.get(0).set(width.get(0), height.get(0), pixels);
                glfwSetWindowIcon(window.getHandle(), images);
            } finally {
                stbi_image_free(pixels);
            }
        }
    }

    /** Cocoa uses an application-level Dock icon. GLFW already runs this code on its UI thread. */
    private static void setDockIcon(ByteBuffer png) {
        long send = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
        long app = invokePPP(objc_getClass("NSApplication"), sel_registerName("sharedApplication"), send);
        long data = invokePPP(objc_getClass("NSData"), sel_registerName("alloc"), send);
        data = invokePPPPP(data, sel_registerName("initWithBytes:length:"), memAddress(png), png.remaining(), send);
        long image = invokePPP(objc_getClass("NSImage"), sel_registerName("alloc"), send);
        image = invokePPPP(image, sel_registerName("initWithData:"), data, send);
        if (image != 0) {
            invokePPPV(app, sel_registerName("setApplicationIconImage:"), image, send);
            invokePPV(image, sel_registerName("release"), send);
        }
        invokePPV(data, sel_registerName("release"), send);
    }
}
