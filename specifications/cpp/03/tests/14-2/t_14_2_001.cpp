#include <cassert>

template <typename T> struct Box { T v; };

int main() {
    Box<int> b;
    b.v = 3;
    assert(b.v == 3);
    return 0;
}
