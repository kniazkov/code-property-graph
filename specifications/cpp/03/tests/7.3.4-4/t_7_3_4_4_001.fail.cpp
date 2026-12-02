namespace A { int x; }
namespace B { int x; }
using namespace A;
using namespace B;

int main() {
    x = 1;
    return 0;
}
