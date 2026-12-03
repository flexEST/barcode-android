class InventoryChecks {
    public static void main(String[] args) {
        eq("001234",Inventory.code(" 001234 "));
        eq(5,Inventory.total(3,"2"));
        eq(999999,Inventory.total(999998,"1"));
        eq(true,Inventory.matches("00123","Hand Soap","SOAP"));
        eq("\"00123\",\"Soap, \"\"Large\"\"\",2\r\n",Inventory.csvRow("00123","Soap, \"Large\"",2));
        eq("\"'=SUM(1+1)\"",Inventory.csvField("=SUM(1+1)"));
        eq("\"'  @name\"",Inventory.csvField("  @name"));
        reject(()->Inventory.code(""));
        reject(()->Inventory.code("A\nB"));
        reject(()->Inventory.total(0,"0"));
        reject(()->Inventory.total(999999,"1"));
        reject(()->Inventory.total(1,"999999999999999"));
        System.out.println("12 inventory and CSV checks passed.");
    }
    static void eq(Object expected,Object value){if(!expected.equals(value))throw new AssertionError(expected+" != "+value);}
    static void reject(Runnable r){try{r.run();}catch(IllegalArgumentException e){return;}throw new AssertionError("expected rejection");}
}
