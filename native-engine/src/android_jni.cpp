#include "isaac/world.hpp"

#include <jni.h>
#include <cstdint>
#include <memory>

namespace {
struct NativeGame {
    isaac::World world{{-220.0F, -90.0F, 220.0F, 90.0F}};
    std::uint32_t playerId{0};

    NativeGame() {
        isaac::Entity player;
        player.kind = isaac::EntityKind::Player;
        player.radius = 5.0F;
        playerId = world.spawn(player);
    }
};

NativeGame* gameFrom(jlong handle) noexcept {
    return reinterpret_cast<NativeGame*>(static_cast<std::uintptr_t>(handle));
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativeCreateWorld(JNIEnv*, jobject) {
    try {
        auto game = std::make_unique<NativeGame>();
        return static_cast<jlong>(reinterpret_cast<std::uintptr_t>(game.release()));
    } catch (...) {
        return 0;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativeSetInput(
    JNIEnv*, jobject, jlong handle, jfloat moveX, jfloat moveY, jfloat shootX, jfloat shootY) {
    if (auto* game = gameFrom(handle)) {
        game->world.setPlayerInput({{moveX, moveY}, {shootX, shootY}});
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativeTick(
    JNIEnv*, jobject, jlong handle, jfloat deltaSeconds) {
    if (auto* game = gameFrom(handle)) {
        try { game->world.tick(deltaSeconds); } catch (...) { /* Reject invalid frame delta safely. */ }
    }
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativePlayerX(JNIEnv*, jobject, jlong handle) {
    if (auto* game = gameFrom(handle)) {
        const auto* player = game->world.find(game->playerId);
        if (player) return player->position.x;
    }
    return 0.0F;
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativePlayerY(JNIEnv*, jobject, jlong handle) {
    if (auto* game = gameFrom(handle)) {
        const auto* player = game->world.find(game->playerId);
        if (player) return player->position.y;
    }
    return 0.0F;
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativeDestroyWorld(JNIEnv*, jobject, jlong handle) {
    delete gameFrom(handle);
}
