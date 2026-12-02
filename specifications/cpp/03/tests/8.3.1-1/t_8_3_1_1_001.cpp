#include <cassert>

int main() {
    int i = 1;
    int* const p = &i;
    *p = 2;
    assert(i == 2);
    return 0;
}
