#include <cassert>

template <class T> T id(T x) { return x; }
template int id<int>(int);

int main() {
    assert(id(1) == 1);
    return 0;
}
