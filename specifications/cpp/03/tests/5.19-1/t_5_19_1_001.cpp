#include <cassert>

enum { N = 4 };
int arr[N];

int main() {
    int local[3 + 1];
    assert(sizeof(arr) == sizeof(int) * 4);
    assert(sizeof(local) == sizeof(int) * 4);
    return 0;
}
