#include <cassert>

static int g = 1;
typedef int MyInt;

int main() {
    MyInt x = 2;
    assert(g + x == 3);
    return 0;
}
