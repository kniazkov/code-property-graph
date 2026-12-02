#include <cassert>

int main() {
    int x = 0;
    switch (1) {
    case 1:
        switch (2) {
        case 2: x = 7; break;
        default: x = 8;
        }
        break;
    default: x = 9;
    }
    assert(x == 7);
    return 0;
}
