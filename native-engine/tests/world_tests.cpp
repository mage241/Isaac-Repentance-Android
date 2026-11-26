#include "isaac/world.hpp"
#include <cassert>
#include <cmath>
#include <stdexcept>
int main() {
    using namespace isaac;
    World world;
    Entity player; player.kind=EntityKind::Player; player.position={0.0F,0.0F}; player.radius=5.0F;
    const auto playerId=world.spawn(player);
    world.setPlayerInput({{1.0F,0.0F},{}});
    world.tick(0.1F);
    const Entity* moved=world.find(playerId);
    assert(moved && std::fabs(moved->position.x-12.0F)<0.001F);
    assert(world.tickCount()==1);
    world.setPlayerInput({{100.0F,0.0F},{}});
    world.tick(0.1F); moved=world.find(playerId);
    assert(moved && moved->position.x<=155.0F);
    assert(world.remove(playerId)); assert(!world.find(playerId)); assert(!world.remove(playerId));
    bool rejectedDelta=false;
    try { world.tick(1.0F); } catch(const std::invalid_argument&) { rejectedDelta=true; }
    assert(rejectedDelta);
    bool rejectedBounds=false;
    try { World invalid({10.0F,0.0F,-10.0F,90.0F}); }
    catch(const std::invalid_argument&) { rejectedBounds=true; }
    assert(rejectedBounds);
    return 0;
}
