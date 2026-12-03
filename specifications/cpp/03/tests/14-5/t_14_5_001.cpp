#include <cassert>

template <typename T> T id(T x) { return x; }
int id(int x) { return x + 1; }

int main() {
    assert(id(3) == 4);
    return 0;
}
