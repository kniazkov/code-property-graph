#include <cassert>
#include <exception>

void h() { }

int main() {
    std::set_terminate(h);
    assert(true);
    return 0;
}
