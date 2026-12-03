class B {
protected:
    int i;
};
class D : public B {
public:
    void bad(B* p) { p->i = 1; }
};

int main() {
    return 0;
}
