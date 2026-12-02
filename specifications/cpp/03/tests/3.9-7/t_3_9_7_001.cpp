class X;

extern X* xp;
X* xp;
extern int arr[];

struct X { int i; };
int arr[10];

int main() {
    X x;
    xp = &x;
    return xp == &x ? 0 : 1;
}
