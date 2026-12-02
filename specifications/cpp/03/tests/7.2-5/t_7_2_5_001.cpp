#include <cassert>

enum E { a = 1, b = 2 };

int main() {
    assert(sizeof(E) == sizeof(a));
    return 0;
}
