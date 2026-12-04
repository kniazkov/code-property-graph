#include <cassert>

void f(char) { }

template <class T> void g(T) { f(1); }

void f(int) { }

int main() {
    g(2);
    assert(true);
    return 0;
}
