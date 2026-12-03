#include <cassert>

class A {
    static int secret;
public:
    static int get(int v = secret) { return v; }
};
int A::secret = 9;

int main() {
    assert(A::get() == 9);
    assert(A::get(2) == 2);
    return 0;
}
