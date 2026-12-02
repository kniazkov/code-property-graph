#include <cassert>

int main() {
    auto int x = 1;
    register int y = 2;
    assert(x + y == 3);
    return 0;
}
