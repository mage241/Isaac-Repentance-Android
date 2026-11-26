#include "isaac/world.hpp"
#include <algorithm>
#include <cassert>
#include <cmath>
#include <stdexcept>

int main() {
    using namespace isaac;
    World world;
    Entity player;
    player.kind = EntityKind::Player;
    player.position = {0.0F, 0.0F};
    player.radius = 5.0F;
    const auto playerId = world.spawn(player);

    world.setPlayerInput({{1.0F, 0.0F}, {}});
    world.tick(0.1F);
    const Entity* moved = world.find(playerId);
    assert(moved && std::fabs(moved->position.x - 12.0F) < 0.001F);
    assert(world.tickCount() == 1);

    // Diagonal movement is normalized and cannot exceed cardinal speed.
    const float beforeDiagonal = moved->position.x;
    world.setPlayerInput({{1.0F, 1.0F}, {}});
    world.tick(0.1F);
    moved = world.find(playerId);
    assert(moved);
    const float dx = moved->position.x - beforeDiagonal;
    const float dy = moved->position.y;
    assert(std::fabs(std::sqrt(dx * dx + dy * dy) - 12.0F) < 0.01F);

    // Room collision clamps the player inside the room.
    world.setPlayerInput({{100.0F, 0.0F}, {}});
    world.tick(0.25F);
    moved = world.find(playerId);
    assert(moved && moved->position.x <= 155.0F);

    assert(world.remove(playerId));
    assert(!world.find(playerId));
    assert(!world.remove(playerId));

    // Enemies chase the player and apply bounded contact damage.
    World chase;
    Entity targetPlayer;
    targetPlayer.kind = EntityKind::Player;
    targetPlayer.radius = 5.0F;
    targetPlayer.health = 6.0F;
    const auto targetPlayerId = chase.spawn(targetPlayer);
    Entity chaser;
    chaser.kind = EntityKind::Enemy;
    chaser.position = {30.0F, 0.0F};
    chaser.radius = 5.0F;
    const auto chaserId = chase.spawn(chaser);
    chase.tick(0.25F);
    const Entity* chased = chase.find(chaserId);
    assert(chased && chased->position.x < 30.0F);
    World contact;
    targetPlayer.health = 6.0F;
    const auto contactPlayerId = contact.spawn(targetPlayer);
    chaser.position = {10.0F, 0.0F};
    contact.spawn(chaser);
    contact.tick(0.01F);
    const Entity* hurtPlayer = contact.find(contactPlayerId);
    assert(hurtPlayer && std::fabs(hurtPlayer->health - 5.0F) < 0.001F);
    assert(chase.find(targetPlayerId));

    // A tear is created along the shooting axis and damages an enemy.
    World combat;
    Entity shooter;
    shooter.kind = EntityKind::Player;
    shooter.radius = 5.0F;
    const auto shooterId = combat.spawn(shooter);
    Entity enemy;
    enemy.kind = EntityKind::Enemy;
    enemy.position = {16.0F, 0.0F};
    enemy.radius = 5.0F;
    enemy.health = 2.0F;
    const auto enemyId = combat.spawn(enemy);
    combat.setPlayerInput({{}, {1.0F, 0.0F}});
    combat.tick(0.05F);
    const Entity* damaged = combat.find(enemyId);
    assert(damaged && std::fabs(damaged->health - 1.0F) < 0.001F);
    assert(combat.find(shooterId));
    const auto tearsAfterHit = std::count_if(
        combat.entities().begin(), combat.entities().end(),
        [](const Entity& entity) { return entity.kind == EntityKind::Tear; });
    assert(tearsAfterHit == 0);


    // Entering another room removes transient entities but preserves player health.
    World roomTransition;
    Entity persistentPlayer;
    persistentPlayer.kind = EntityKind::Player;
    persistentPlayer.health = 4.0F;
    persistentPlayer.radius = 5.0F;
    const auto persistentPlayerId = roomTransition.spawn(persistentPlayer);
    Entity roomEnemy;
    roomEnemy.kind = EntityKind::Enemy;
    roomEnemy.position = {25.0F, 0.0F};
    roomTransition.spawn(roomEnemy);
    roomTransition.setPlayerInput({{1.0F, 0.0F}, {1.0F, 0.0F}});
    roomTransition.tick(0.05F);
    const auto* playerBeforeTransition = roomTransition.find(persistentPlayerId);
    assert(playerBeforeTransition && std::fabs(playerBeforeTransition->health - 4.0F) < 0.001F);
    roomTransition.clearRoomEntities();
    assert(roomTransition.entities().size() == 1);
    const auto* playerAfterTransition = roomTransition.find(persistentPlayerId);
    assert(playerAfterTransition && std::fabs(playerAfterTransition->health - 4.0F) < 0.001F);
    assert(std::fabs(playerAfterTransition->position.x) < 0.001F);
    roomTransition.tick(0.05F);
    assert(roomTransition.entities().size() == 1);

    bool rejectedDelta = false;
    try { combat.tick(1.0F); }
    catch (const std::invalid_argument&) { rejectedDelta = true; }
    assert(rejectedDelta);

    bool rejectedBounds = false;
    try { World invalid({10.0F, 0.0F, -10.0F, 90.0F}); }
    catch (const std::invalid_argument&) { rejectedBounds = true; }
    assert(rejectedBounds);
    return 0;
}
