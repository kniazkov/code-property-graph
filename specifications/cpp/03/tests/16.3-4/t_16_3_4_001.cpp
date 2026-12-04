#include <cassert>

#define ADD(a, b) ((a) + (b))

int main() {
    assert(ADD(1, 2) == 3);
    return 0;
}
