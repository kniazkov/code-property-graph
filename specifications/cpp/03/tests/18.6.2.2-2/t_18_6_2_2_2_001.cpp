#include <cassert>
#include <exception>

void h() { throw 1; }

int main() {
    std::unexpected_handler p = h;
    assert(p != 0);
    return 0;
}
