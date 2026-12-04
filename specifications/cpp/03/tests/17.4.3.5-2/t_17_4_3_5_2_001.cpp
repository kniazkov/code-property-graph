#include <cassert>
#include <exception>

void h() { }

int main() {
    std::terminate_handler previous = std::set_terminate(h);
    assert(previous != 0);
    std::terminate_handler current = std::set_terminate(0);
    assert(current == h);
    return 0;
}
