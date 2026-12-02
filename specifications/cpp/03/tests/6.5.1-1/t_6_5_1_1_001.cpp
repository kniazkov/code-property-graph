#include <cassert>

int main() {
    int x = 0;
    while (x < 3) x++;
    assert(x == 3);
    int y = 5;
    while (y < 3) y++;
    assert(y == 5);
    return 0;
}
