class B { public: int v; };
class D : B { };

int main() {
    D d;
    d.v = 1;
    return 0;
}
