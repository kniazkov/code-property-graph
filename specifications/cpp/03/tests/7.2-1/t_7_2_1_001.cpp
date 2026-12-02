#include <cassert>

enum { a, b, c = 0 };
enum { d, e, f = e + 2 };

int main() {
    assert(a == 0);
    assert(b == 1);
    assert(c == 0);
    assert(d == 0);
    assert(e == 1);
    assert(f == 3);
    return 0;
}
