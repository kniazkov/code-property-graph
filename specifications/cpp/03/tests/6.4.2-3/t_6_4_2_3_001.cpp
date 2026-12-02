#include <cassert>

int main() {
    int x = 0;
    switch (5) {
    case 1: x = 1; break;
    default: x = 9;
    }
    assert(x == 9);
    return 0;
}
