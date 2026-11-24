#pragma once

#include <atomic>

namespace isaac::runtime {

inline constexpr int kNativeApiVersion = 1;
inline constexpr char kNotInitialized[] =
    "Native host is loaded but not initialized.";
inline constexpr char kInitialized[] =
    "Native host initialized (API 1). J511 native static-recompilation engine is not linked.";

/**
 * Thread-safe lifecycle state shared by the JNI host and native unit tests.
 *
 * This deliberately models host lifecycle only. It is not an x86 emulator,
 * PE loader, Win32 implementation, or game runtime.
 */
class HostState final {
public:
    void initialize() noexcept {
        initialized_.store(true, std::memory_order_release);
    }

    void shutdown() noexcept {
        initialized_.store(false, std::memory_order_release);
    }

    [[nodiscard]] bool isInitialized() const noexcept {
        return initialized_.load(std::memory_order_acquire);
    }

    [[nodiscard]] const char* status() const noexcept {
        return isInitialized() ? kInitialized : kNotInitialized;
    }

private:
    std::atomic<bool> initialized_{false};
};

inline HostState& hostState() noexcept {
    static HostState state;
    return state;
}

}  // namespace isaac::runtime
