#include <cassert>

int main() {
    int x = 1;
    int* p = &x;
    int arr[2] = {1, 2};
    assert(*p == 1);
    assert(arr[1] == 2);
    return 0;
}
