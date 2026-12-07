#include <cassert>
#include <memory>
#include <new>

int main() {
    std::allocator<char> a;
    bool threw = false;
    try {
        a.allocate(a.max_size());
    } catch (std::bad_alloc&) {
        threw = true;
    } catch (...) {
        threw = true;
    }
    assert(threw);
    return 0;
}
