#include <cassert>
#include <exception>

void h() { throw 1; }

int main() {
    std::set_unexpected(h);
    assert(true);
    return 0;
}
