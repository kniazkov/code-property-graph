#include <cassert>

enum E { v = 1 };

int main() {
    E e = v;
    assert(e == v);
    return 0;
}
