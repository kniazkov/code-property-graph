#include <cassert>

union U { int a; char* b; };

int main() {
    U u = { 3 };
    assert(u.a == 3);
    return 0;
}
