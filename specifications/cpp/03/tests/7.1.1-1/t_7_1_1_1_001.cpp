#include <cassert>

static int g = 1;

int main() {
    static int x = 2;
    assert(g + x == 3);
    return 0;
}
