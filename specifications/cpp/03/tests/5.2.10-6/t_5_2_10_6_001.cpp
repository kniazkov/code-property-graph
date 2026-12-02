#include <cassert>

void target() {}

int main() {
    void (*first)() = &target;
    void (*second)() = reinterpret_cast<void (*)()>(first);
    assert(second == first);
    return 0;
}
