#include "isaac/world.hpp"

#include <jni.h>
#include <cstdint>
#include <memory>
#include <vector>

namespace {
struct NativeGame {
    isaac::World world{{-190.0F, -85.0F, 190.0F, 85.0F}};
    std::uint32_t playerId{0};

    NativeGame() {
        isaac::Entity player;
        player.kind = isaac::EntityKind::Player;
        player.radius = 5.0F;
        player.health = 6.0F;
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

extern "C" JNIEXPORT jboolean JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativeSetPlayerHealth(JNIEnv*, jobject, jlong handle, jfloat health) {
    if (auto* game = gameFrom(handle)) return game->world.setPlayerHealth(health) ? JNI_TRUE : JNI_FALSE;
    return JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativeClearRoom(JNIEnv*, jobject, jlong handle) {
    if (auto* game = gameFrom(handle)) game->world.clearRoomEntities();
}

extern "C" JNIEXPORT void JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativeTick(
    JNIEnv*, jobject, jlong handle, jfloat deltaSeconds) {
    if (auto* game = gameFrom(handle)) {
        try { game->world.tick(deltaSeconds); } catch (...) { /* Reject invalid frame delta safely. */ }
    }
}

extern "C" JNIEXPORT jint JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativeSpawnEnemy(
    JNIEnv*, jobject, jlong handle, jfloat x, jfloat y, jfloat health) {
    if (auto* game = gameFrom(handle)) {
        isaac::Entity enemy;
        enemy.kind = isaac::EntityKind::Enemy;
        enemy.position = {x, y};
        enemy.radius = 7.0F;
        enemy.health = health > 0.0F ? health : 1.0F;
        return static_cast<jint>(game->world.spawn(enemy));
    }
    return 0;
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativeSnapshot(JNIEnv* env, jobject, jlong handle) {
    auto* game = gameFrom(handle);
    if (!game) return env->NewFloatArray(0);
    const auto& entities = game->world.entities();
    constexpr jsize stride = 6;
    const jsize count = static_cast<jsize>(entities.size());
    jfloatArray result = env->NewFloatArray(count * stride);
    if (!result) return nullptr;
    std::vector<jfloat> packed;
    packed.reserve(static_cast<std::size_t>(count * stride));
    for (const auto& entity : entities) {
        packed.push_back(static_cast<jfloat>(entity.kind));
        packed.push_back(static_cast<jfloat>(entity.id));
        packed.push_back(entity.position.x);
        packed.push_back(entity.position.y);
        packed.push_back(entity.radius);
        packed.push_back(entity.health);
    }
    env->SetFloatArrayRegion(result, 0, static_cast<jsize>(packed.size()), packed.data());
    return result;
}

extern "C" JNIEXPORT jfloat JNICALL
Java_com_mage241_isaacandroid_NativeEngine_nativePlayerHealth(JNIEnv*, jobject, jlong handle) {
    if (auto* game = gameFrom(handle)) {
        const auto* player = game->world.find(game->playerId);
        if (player) return player->health;
    }
    return 0.0F;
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
