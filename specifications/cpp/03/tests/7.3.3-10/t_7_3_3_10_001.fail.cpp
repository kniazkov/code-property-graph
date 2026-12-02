namespace A { int x; }
namespace B { int x; }
using A::x;
using B::x;

int main() {
    return 0;
}
