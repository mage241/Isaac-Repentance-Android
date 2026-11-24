#include "native_runtime_state.h"

#include <cassert>
#include <cstring>
#include <thread>
#include <vector>

int main() {
    isaac::runtime::HostState state;

    assert(!state.isInitialized());
    assert(std::strcmp(state.status(), isaac::runtime::kNotInitialized) == 0);

    state.initialize();
    assert(state.isInitialized());
    assert(std::strcmp(state.status(), isaac::runtime::kInitialized) == 0);

    // Lifecycle operations are intentionally idempotent.
    state.initialize();
    assert(state.isInitialized());
    state.shutdown();
    state.shutdown();
    assert(!state.isInitialized());

    // Concurrent readers/writers must always observe a valid state string.
    std::vector<std::thread> workers;
    for (int i = 0; i < 8; ++i) {
        workers.emplace_back([&state, i] {
            for (int n = 0; n < 10000; ++n) {
                if ((n + i) % 2 == 0) {
                    state.initialize();
                } else {
                    state.shutdown();
                }
                const char* current = state.status();
                assert(std::strcmp(current, isaac::runtime::kInitialized) == 0 ||
                       std::strcmp(current, isaac::runtime::kNotInitialized) == 0);
            }
        });
    }
    for (auto& worker : workers) {
        worker.join();
    }

    state.shutdown();
    assert(!state.isInitialized());
    return 0;
}
