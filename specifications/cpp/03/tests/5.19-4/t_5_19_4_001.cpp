#include <cassert>

int g = 7;
int arr[3] = {1, 2, 3};
int* gp = &g;
int* ap = &arr[1];

int main() {
    assert(*gp == 7);
    assert(*ap == 2);
    return 0;
}
