#include <cassert>
#include <new>

void h() { }

int main() {
    std::set_new_handler(0);
    std::new_handler first = std::set_new_handler(h);
    assert(first == 0);
    std::new_handler second = std::set_new_handler(0);
    assert(second == h);
    return 0;
}
