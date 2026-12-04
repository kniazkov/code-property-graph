#include <cassert>

template <class T> int f(T (*p)(T)) { return 1; }
int g(int) { return 0; }
int g(char) { return 0; }

int main() {
    assert(f(g) == 1);
    return 0;
}
