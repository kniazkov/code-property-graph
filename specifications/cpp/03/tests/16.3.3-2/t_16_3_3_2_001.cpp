#include <cassert>

#define CAT(a, b) a ## b

int main() {
    int xy = 4;
    assert(CAT(x, y) == 4);
    return 0;
}
