#include <cassert>
#include <new>

int main() {
    std::bad_alloc a;
    std::bad_alloc b(a);
    a = b;
    assert(true);
    return 0;
}
