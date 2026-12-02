#include <cassert>

enum Color { red = 1, blue = 2 };

int main() {
    int small = 300;
    long wide = small;
    assert(wide == 300);
    int from_enum = blue;
    assert(from_enum == 2);
    return 0;
}
