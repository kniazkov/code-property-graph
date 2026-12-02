#include <cassert>

int main() {
    int a = 5;
    a += 3;
    assert(a == 8);
    int arr[3] = {0, 0, 0};
    int* p = arr;
    p += 2;
    assert(p == arr + 2);
    return 0;
}
