namespace M { class B { }; }

namespace N {
    class Y : public M::B {
        class X {
            int a[4];
        };
    };
}

int main() {
    return 0;
}
