#include <cassert>

inline int& counter() {
    static int n = 0;
    return n;
}

int main() {
    counter() = 3;
    assert(counter() == 3);
    return 0;
}
