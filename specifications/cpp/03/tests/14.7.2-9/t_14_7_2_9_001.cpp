#include <cassert>

char* p = 0;
template <class T> T g(T x = &p) { return x; }
template int g<int>(int);

int main() {
    assert(g(1) == 1);
    return 0;
}
