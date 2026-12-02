#include <cassert>

typedef int MyInt;

int f() { return 1; }

int main() {
    MyInt x = 2;
    int (*fp)() = f;
    assert(x == 2);
    assert(fp() == 1);
    return 0;
}
