#include <cstddef>

struct B {
    virtual ~B() {}
private:
    static void operator delete(void*);
};
struct D : B { };

int main() {
    B* p = new D;
    delete p;
    return 0;
}
