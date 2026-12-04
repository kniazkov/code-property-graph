#include <cassert>
#include <exception>

void h() { }

int main() {
    std::set_terminate(h);
    std::terminate_handler prev = std::set_terminate(0);
    assert(prev == h);
    return 0;
}
