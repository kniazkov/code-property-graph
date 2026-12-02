#include <cassert>

int main() {
    int x = 0;
    switch (3) {
    case 1: x = 1; break;
    case 2: x = 2; break;
    default: x = 4;
    }
    assert(x == 4);
    int y = 0;
    switch (5) {
    case 1: y = 1; break;
    }
    assert(y == 0);
    return 0;
}
