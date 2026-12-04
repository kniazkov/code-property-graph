#include <cassert>
#include <new>

int main() {
    try {
        throw std::bad_alloc();
    } catch (const std::bad_alloc&) {
        assert(true);
    }
    return 0;
}
