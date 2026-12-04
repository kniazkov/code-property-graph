#include <cassert>
#include <exception>

void h() { }

int main() {
    std::terminate_handler p = h;
    assert(p != 0);
    return 0;
}
