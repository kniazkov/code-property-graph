namespace A { struct y { }; }
namespace B { int y; }
namespace C { using namespace A; using namespace B; }

int main() {
    int v = C::y;
    return v;
}
