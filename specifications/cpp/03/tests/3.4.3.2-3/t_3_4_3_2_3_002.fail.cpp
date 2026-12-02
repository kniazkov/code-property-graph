namespace A { int a = 1; }
namespace B { int a = 2; }
namespace C { using namespace A; using namespace B; }

int main() {
    return C::a;
}
