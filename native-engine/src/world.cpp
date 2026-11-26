#include "isaac/world.hpp"
#include <algorithm>
#include <cmath>
#include <stdexcept>
namespace isaac {
namespace {
constexpr float kPlayerSpeed = 120.0F;
float clampInput(float value) noexcept { return std::clamp(value, -1.0F, 1.0F); }
}
World::World(RoomBounds bounds) : bounds_(bounds) {
    if (!(bounds_.left < bounds_.right) || !(bounds_.top < bounds_.bottom))
        throw std::invalid_argument("Room bounds must have positive area");
}
std::uint32_t World::spawn(Entity entity) {
    entity.id = nextId_++; entity.active = true; clampToRoom(entity);
    entities_.push_back(entity); return entity.id;
}
bool World::remove(std::uint32_t id) {
    const auto oldSize = entities_.size();
    std::erase_if(entities_, [id](const Entity& entity) { return entity.id == id; });
    return entities_.size() != oldSize;
}
void World::setPlayerInput(InputState input) noexcept {
    input_.move = {clampInput(input.move.x), clampInput(input.move.y)};
    input_.shoot = {clampInput(input.shoot.x), clampInput(input.shoot.y)};
}
void World::tick(float deltaSeconds) {
    if (!std::isfinite(deltaSeconds) || deltaSeconds < 0.0F || deltaSeconds > 0.25F)
        throw std::invalid_argument("deltaSeconds must be finite and in [0, 0.25]");
    for (Entity& entity : entities_) {
        if (!entity.active) continue;
        if (entity.kind == EntityKind::Player) entity.velocity = input_.move * kPlayerSpeed;
        entity.position = entity.position + entity.velocity * deltaSeconds;
        clampToRoom(entity);
    }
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
