#include <cassert>

#define CAT(a, b) a ## b

int main() {
    assert(CAT(1, 2) == 12);
    return 0;
}
