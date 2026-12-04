#include <cassert>

template <int* a> struct R { int v; };

int p;
int main() {
    R<&p> w;
    w.v = 2;
    assert(w.v == 2);
    return 0;
}
