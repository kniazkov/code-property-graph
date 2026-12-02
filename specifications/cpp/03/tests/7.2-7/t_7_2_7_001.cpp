#include <cassert>

enum A { a1 = 0 };
enum B { b1 = 0 };

int main() {
    assert(sizeof(A) == sizeof(B));
    return 0;
}
