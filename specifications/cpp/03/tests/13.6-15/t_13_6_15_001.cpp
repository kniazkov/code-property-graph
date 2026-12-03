#include <cassert>

enum E { A, B };

int main() {
    assert(A < B);
    assert(A != B);
    int x = 0;
    int* p = &x;
    assert(p == p);
    return 0;
}
