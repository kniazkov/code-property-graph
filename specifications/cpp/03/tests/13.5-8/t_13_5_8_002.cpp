struct A { int v; };
A operator+(const A& x, const A& y = A()) { A r; r.v = x.v + y.v; return r; }

int main() {
    return 0;
}
