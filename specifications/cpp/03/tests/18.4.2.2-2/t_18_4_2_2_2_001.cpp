#include <cassert>
#include <new>

void h() { throw std::bad_alloc(); }

int main() {
    std::new_handler p = h;
    assert(p != 0);
    return 0;
}
