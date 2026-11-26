#include "isaac/world.hpp"
#include <algorithm>
#include <cmath>
#include <stdexcept>

namespace isaac {
namespace {
constexpr float kPlayerSpeed = 120.0F;
constexpr float kTearSpeed = 240.0F;
constexpr float kTearLifetime = 1.6F;
constexpr float kShotInterval = 0.25F;
float clampInput(float value) noexcept { return std::clamp(value, -1.0F, 1.0F); }
float length(Vec2 v) noexcept { return std::sqrt(v.x * v.x + v.y * v.y); }
Vec2 normalized(Vec2 v) noexcept {
    const float magnitude = length(v);
    return magnitude > 0.0001F ? v * (1.0F / magnitude) : Vec2{};
}
float distanceSquared(Vec2 a, Vec2 b) noexcept {
    const float dx = a.x - b.x;
    const float dy = a.y - b.y;
    return dx * dx + dy * dy;
}
}

World::World(RoomBounds bounds) : bounds_(bounds) {
    if (!(bounds_.left < bounds_.right) || !(bounds_.top < bounds_.bottom))
        throw std::invalid_argument("Room bounds must have positive area");
}

std::uint32_t World::spawn(Entity entity) {
    entity.id = nextId_++;
    entity.active = true;
    clampToRoom(entity);
    entities_.push_back(entity);
    return entity.id;
}

bool World::remove(std::uint32_t id) {
    const auto oldSize = entities_.size();
    std::erase_if(entities_, [id](const Entity& entity) { return entity.id == id; });
    return entities_.size() != oldSize;
}

bool World::setPlayerHealth(float health) noexcept {
    if (!std::isfinite(health) || health < 0.0F || health > 99.0F) return false;
    const auto player = std::find_if(entities_.begin(), entities_.end(),
        [](const Entity& entity) { return entity.kind == EntityKind::Player; });
    if (player == entities_.end()) return false;
    player->health = health;
    return true;
}

void World::clearRoomEntities() noexcept {
    std::erase_if(entities_, [](const Entity& entity) { return entity.kind != EntityKind::Player; });
    for (Entity& entity : entities_) {
        entity.position = {};
        entity.velocity = {};
    }
    input_ = {};
    shootCooldown_ = 0.0F;
    contactDamageCooldown_ = 0.0F;
}

void World::setPlayerInput(InputState input) noexcept {
    input_.move = {clampInput(input.move.x), clampInput(input.move.y)};
    input_.shoot = normalized({clampInput(input.shoot.x), clampInput(input.shoot.y)});
}

void World::tick(float deltaSeconds) {
    if (!std::isfinite(deltaSeconds) || deltaSeconds < 0.0F || deltaSeconds > 0.25F)
        throw std::invalid_argument("deltaSeconds must be finite and in [0, 0.25]");

    shootCooldown_ = std::max(0.0F, shootCooldown_ - deltaSeconds);
    contactDamageCooldown_ = std::max(0.0F, contactDamageCooldown_ - deltaSeconds);
    const auto initialPlayer = std::find_if(entities_.begin(), entities_.end(),
        [](const Entity& entity) { return entity.active && entity.kind == EntityKind::Player; });
    const Vec2 playerPosition = initialPlayer == entities_.end() ? Vec2{} : initialPlayer->position;
    const float moveMagnitude = length(input_.move);
    const Vec2 movement = moveMagnitude > 1.0F ? normalized(input_.move) : input_.move;

    for (Entity& entity : entities_) {
        if (!entity.active) continue;
        if (entity.kind == EntityKind::Player) {
            entity.velocity = movement * kPlayerSpeed;
        } else if (entity.kind == EntityKind::Enemy) {
            entity.velocity = normalized(playerPosition + Vec2{-entity.position.x, -entity.position.y}) * 32.0F;
        }
        entity.position = entity.position + entity.velocity * deltaSeconds;
        if (entity.kind == EntityKind::Tear) {
            entity.lifetime -= deltaSeconds;
            const bool outside = entity.position.x < bounds_.left || entity.position.x > bounds_.right ||
                                 entity.position.y < bounds_.top || entity.position.y > bounds_.bottom;
            if (outside || entity.lifetime <= 0.0F) entity.active = false;
        } else {
            clampToRoom(entity);
        }
    }

    // Fire from the player along the independent shooting axis.
    if (length(input_.shoot) > 0.1F && shootCooldown_ <= 0.0F) {
        const auto playerIt = std::find_if(entities_.begin(), entities_.end(),
            [](const Entity& entity) { return entity.active && entity.kind == EntityKind::Player; });
        if (playerIt != entities_.end()) {
            Entity tear;
            tear.id = nextId_++;
            tear.kind = EntityKind::Tear;
            tear.position = playerIt->position + input_.shoot * (playerIt->radius + 3.0F);
            tear.velocity = input_.shoot * kTearSpeed;
            tear.radius = 3.0F;
            tear.damage = 1.0F;
            tear.lifetime = kTearLifetime;
            tear.active = true;
            entities_.push_back(tear);
            shootCooldown_ = kShotInterval;
        }
    }

    // Enemies chase the player and deal periodic contact damage.
    if (contactDamageCooldown_ <= 0.0F) {
        auto playerIt = std::find_if(entities_.begin(), entities_.end(),
            [](const Entity& entity) { return entity.active && entity.kind == EntityKind::Player; });
        if (playerIt != entities_.end()) {
            for (const Entity& enemy : entities_) {
                if (!enemy.active || enemy.kind != EntityKind::Enemy) continue;
                const float combinedRadius = playerIt->radius + enemy.radius;
                if (distanceSquared(playerIt->position, enemy.position) <= combinedRadius * combinedRadius) {
                    playerIt->health = std::max(0.0F, playerIt->health - 1.0F);
                    contactDamageCooldown_ = 0.75F;
                    break;
                }
            }
        }
    }

    // Tears damage the first enemy they overlap.
    for (Entity& tear : entities_) {
        if (!tear.active || tear.kind != EntityKind::Tear) continue;
        for (Entity& enemy : entities_) {
            if (!enemy.active || enemy.kind != EntityKind::Enemy) continue;
            const float combinedRadius = tear.radius + enemy.radius;
            if (distanceSquared(tear.position, enemy.position) <= combinedRadius * combinedRadius) {
                enemy.health -= tear.damage;
                tear.active = false;
                break;
            }
        }
    }

    std::erase_if(entities_, [](const Entity& entity) {
        return !entity.active || (entity.kind == EntityKind::Enemy && entity.health <= 0.0F);
    });
    ++tickCount_;
}

const Entity* World::find(std::uint32_t id) const noexcept {
    const auto it = std::find_if(entities_.begin(), entities_.end(),
        [id](const Entity& entity) { return entity.id == id; });
    return it == entities_.end() ? nullptr : &*it;
}

void World::clampToRoom(Entity& entity) const noexcept {
    const float radius = std::max(0.0F, entity.radius);
    entity.position.x = std::clamp(entity.position.x, bounds_.left + radius, bounds_.right - radius);
    entity.position.y = std::clamp(entity.position.y, bounds_.top + radius, bounds_.bottom - radius);
}

} // namespace isaac
