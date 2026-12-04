#include <cassert>
#include <exception>

void h() { throw 1; }

int main() {
    std::set_unexpected(h);
    std::unexpected_handler prev = std::set_unexpected(h);
    assert(prev == h);
    return 0;
}
