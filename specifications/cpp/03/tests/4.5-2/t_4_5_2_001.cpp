#include <cassert>

enum Color { red, green, blue };

int main() {
    Color c = green;
    int promoted = c;
    assert(promoted == 1);
    return 0;
}
