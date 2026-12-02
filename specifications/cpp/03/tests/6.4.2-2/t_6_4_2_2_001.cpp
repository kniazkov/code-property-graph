#include <cassert>

enum Color { red, green, blue };

int main() {
    int x = 0;
    switch (green) {
    case red: x = 1; break;
    case green: x = 2; break;
    }
    assert(x == 2);
    return 0;
}
