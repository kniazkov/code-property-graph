#include <cassert>

template <class T> T f(T x) { return x; }
int f(int x) { return x + 1; }

int main() {
    assert(f(3) == 4);
    return 0;
}
