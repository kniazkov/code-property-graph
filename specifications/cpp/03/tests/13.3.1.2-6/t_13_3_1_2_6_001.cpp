#include <cassert>

struct A { operator int() const { return 1; } };
A operator+(const A&, const A&) { A r; return r; }

int main() {
    A a, b;
    A c = a + b;
    (void)c;
    assert(static_cast<int>(a) == 1);
    return 0;
}
