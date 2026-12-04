#include <cassert>
#include <new>

void h() { }

int main() {
    std::set_new_handler(h);
    std::new_handler current = std::set_new_handler(0);
    assert(current == h);
    return 0;
}
