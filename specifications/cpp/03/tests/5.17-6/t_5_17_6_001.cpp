#include <cassert>

int main() {
    int x = 1, y = 2;
    int& rx = x;
    rx = y;
    assert(x == 2 && y == 2);
    return 0;
}
