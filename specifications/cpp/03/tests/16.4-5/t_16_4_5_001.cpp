#include <cassert>

#define LINE 200
int main() {
#line LINE
    assert(__LINE__ == 200);
    return 0;
}
