#pragma once
#include <cstdint>
#include <vector>
namespace isaac {
struct Vec2 {
    float x{0.0F}; float y{0.0F};
    constexpr Vec2 operator+(Vec2 rhs) const noexcept { return {x + rhs.x, y + rhs.y}; }
    constexpr Vec2 operator*(float scalar) const noexcept { return {x * scalar, y * scalar}; }
};
enum class EntityKind : std::uint8_t { Player, Tear, Enemy, Pickup };
struct Entity {
    std::uint32_t id{0}; EntityKind kind{EntityKind::Enemy};
    Vec2 position{}; Vec2 velocity{};
    float radius{0.0F}; float health{1.0F}; float damage{1.0F};
    float lifetime{0.0F}; bool active{true};
};
struct RoomBounds { float left{-160.0F}; float top{-90.0F}; float right{160.0F}; float bottom{90.0F}; };
struct InputState { Vec2 move{}; Vec2 shoot{}; };
class World final {
public:
    explicit World(RoomBounds bounds = {});
    std::uint32_t spawn(Entity entity);
    bool remove(std::uint32_t id);
    void clearRoomEntities() noexcept;
    bool setPlayerHealth(float health) noexcept;
    void setPlayerInput(InputState input) noexcept;
    void tick(float deltaSeconds);
    const std::vector<Entity>& entities() const noexcept { return entities_; }
    const Entity* find(std::uint32_t id) const noexcept;
    std::uint64_t tickCount() const noexcept { return tickCount_; }
private:
    void clampToRoom(Entity& entity) const noexcept;
    RoomBounds bounds_; std::vector<Entity> entities_; InputState input_{};
    std::uint32_t nextId_{1}; std::uint64_t tickCount_{0};
    float shootCooldown_{0.0F};
    float contactDamageCooldown_{0.0F};
};
} // namespace isaac
