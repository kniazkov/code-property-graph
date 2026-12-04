#include <cassert>
#include <exception>

void h() { }

int main() {
    std::terminate_handler t = std::set_terminate(h);
    assert(t != 0);
    return 0;
}
