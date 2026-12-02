#include <cassert>

int main() {
    int value = 1;
    int* p = &value;
    int* const* q = &p;
    assert(**q == 1);
    return 0;
}
