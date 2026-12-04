#include <cassert>
#include <new>

void h() { }

int main() {
    std::new_handler p = h;
    assert(p != 0);
    return 0;
}
