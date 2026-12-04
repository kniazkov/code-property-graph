#include <cassert>
#include <exception>

void h() { throw 1; }

int main() {
    std::set_unexpected(h);
    std::unexpected_handler current = std::set_unexpected(h);
    assert(current == h);
    return 0;
}
