struct A { ~A() {} };
union U { A a; };

int main() {
    return 0;
}
