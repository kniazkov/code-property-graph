#include <cassert>

template <class E, int size> struct buffer { E v; };

void f(buffer<char, 1024>& b) { b.v = 'x'; }

int main() {
    buffer<char, 2 * 512> x;
    x.v = 'a';
    f(x);
    assert(x.v == 'x');
    return 0;
}
