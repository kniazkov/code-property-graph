#include <cassert>
#include <exception>

void h() { }

int main() {
    std::set_terminate(h);
    std::terminate_handler current = std::set_terminate(0);
    assert(current == h);
    return 0;
}
