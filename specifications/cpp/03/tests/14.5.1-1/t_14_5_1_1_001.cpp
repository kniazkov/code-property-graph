#include <cassert>

template <class T> struct Box { T v; };

int main() {
    Box<int> a;
    Box<double> b;
    a.v = 1;
    b.v = 2.5;
    assert(a.v == 1);
    assert(b.v == 2.5);
    return 0;
}
