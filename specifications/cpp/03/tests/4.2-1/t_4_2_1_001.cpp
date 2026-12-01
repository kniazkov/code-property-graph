#include <cassert>

int main() {
    int a[3] = {10, 20, 30};
    int* p = a;
    assert(p == &a[0]);
    assert(*p == 10);

    int b[] = {1, 2};
    int* q = b;
    assert(q == &b[0]);

    const char* text = "abc";
    assert(text[0] == 'a');

    return 0;
}
