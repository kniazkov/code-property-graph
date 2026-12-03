#include <cassert>

int main() {
    union { int a; char* p; };
    a = 1;
    assert(a == 1);
    return 0;
}
