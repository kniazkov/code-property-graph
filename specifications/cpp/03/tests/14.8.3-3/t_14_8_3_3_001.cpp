#include <cassert>

template <class T> T max(T a, T b) { return a > b ? a : b; }
int max(int a, int b) { return a > b ? a : b; }

int main() {
    int a = 1;
    char c = 2;
    assert(max(a, c) == 2);
    return 0;
}
