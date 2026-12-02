#include <cassert>

const int N = 4;
int arr[N];

int main() {
    assert(sizeof(arr) == sizeof(int) * 4);
    return 0;
}
