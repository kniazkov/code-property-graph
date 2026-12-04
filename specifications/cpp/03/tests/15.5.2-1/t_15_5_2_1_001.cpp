#include <cassert>
#include <exception>

void h() { }

int main() {
    std::set_unexpected(h);
    assert(true);
    return 0;
}
