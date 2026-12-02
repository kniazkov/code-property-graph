#include <cassert>

enum color { red, yellow, green = 20, blue };

int main() {
    color col = red;
    int i = yellow;
    assert(i == 1);
    assert(col == red);
    return 0;
}
