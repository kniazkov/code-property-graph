int count = 0;
int next() { return ++count; }
int f(int x = next());
int f(int x) { return x; }

int g() { return f() + f(2); }
int two() { return f() + f(); }
int (*p)(int) = &f;

int main() {
    int once = g();
    int twice = two();
    int explicitValue = p(5);
    return count == 3 && once == 3 && twice == 5 && explicitValue == 5 ? 0 : 1;
}
