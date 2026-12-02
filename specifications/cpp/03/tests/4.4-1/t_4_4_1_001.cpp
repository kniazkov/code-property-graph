#include <cassert>

int main() {
    int value = 1;
    int* p = &value;
    const int* q = p;
    assert(*q == 1);
    return 0;
}
