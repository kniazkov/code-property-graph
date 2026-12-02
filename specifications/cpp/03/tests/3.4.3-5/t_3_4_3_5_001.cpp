struct C {
    typedef int I;
};

void destroy(int* p) {
    p->C::I::~I();
}

int main() {
    int n = 0;
    destroy(&n);
    return 0;
}
