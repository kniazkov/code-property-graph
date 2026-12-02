#include <cassert>

enum E { a = 0, b = 3 };

int main() {
    E e = static_cast<E>(2);
    assert(static_cast<int>(e) == 2);
    return 0;
}
