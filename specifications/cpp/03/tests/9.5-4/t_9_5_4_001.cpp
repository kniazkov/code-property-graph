#include <cassert>

union { int aa; char* p; } obj, *ptr = &obj;

int main() {
    ptr->aa = 1;
    assert(obj.aa == 1);
    return 0;
}
