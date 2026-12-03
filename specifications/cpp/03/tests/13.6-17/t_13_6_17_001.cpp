#include <cassert>

int main() {
    assert((5 & 3) == 1);
    assert((5 | 2) == 7);
    assert((1 << 3) == 8);
    return 0;
}
