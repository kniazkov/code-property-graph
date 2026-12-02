#include <cassert>

enum E { a = 0, b = 10 };

int main() {
    E e = static_cast<E>(5);
    assert(static_cast<int>(e) == 5);
    return 0;
}
