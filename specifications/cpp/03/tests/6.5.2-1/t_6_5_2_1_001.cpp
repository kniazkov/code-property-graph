#include <cassert>

int main() {
    int x = 0;
    do { x++; } while (x < 2);
    assert(x == 2);
    return 0;
}
