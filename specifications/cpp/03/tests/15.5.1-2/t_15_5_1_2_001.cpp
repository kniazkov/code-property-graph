#include <cassert>
#include <exception>

void h() { }

int main() {
    std::terminate_handler old = std::set_terminate(h);
    assert(old != 0);
    return 0;
}
