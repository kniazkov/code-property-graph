#include <cassert>

int main() {
    int x = 0;
    switch (2) {
    case 1: x = 1; break;
    case 2: x = 2; break;
    default: x = 3;
    }
    assert(x == 2);
    return 0;
}
