#include <cassert>

#define CAT(a, b) a ## b

int main() {
    int xy = 3;
    assert(CAT(x, y) == 3);
    return 0;
}
