#include <cassert>

struct A { static const int N = 4; };
const int A::N;
int arr[A::N];

int main() {
    assert(sizeof(arr) == 4 * sizeof(int));
    return 0;
}
