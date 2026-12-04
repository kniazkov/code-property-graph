#include <cassert>

template <class T> int f(T[5]) { return 1; }

int main() {
    assert(f<int>(0) == 1);
    return 0;
}
