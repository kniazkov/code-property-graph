#include <cassert>

enum E { A, B };

int main() {
    E e = A;
    e = B;
    assert(e == B);
    return 0;
}
